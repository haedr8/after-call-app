package com.aftercall.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.util.Calendar

// تذكيرات على الجهاز فقط: تبديل الدهن، وحفظ نسخة احتياطية.
//
// الفحص يصير بثلاث مناسبات: منبّه يومي الساعة 10 الصبح، وبعد كل مكالمة،
// ومن يفتح التطبيق. إعادة تشغيل الهاتف تمسح المنبّه، فترجعه أول مكالمة أو
// أول فتح، ولهذا ما نحتاج صلاحية إضافية.
object Remind {

    const val DAY = 86_400_000L
    const val BACKUP_DAYS = 30
    private const val BACKUP_AGAIN = 7
    private const val CH = "reminders"
    const val ID_OIL = 301
    const val ID_BACKUP = 302

    private fun p(c: Context) = c.getSharedPreferences("remind", Context.MODE_PRIVATE)

    // ---- الحساب (بدون أندرويد حتى ينفحص) ----

    fun dueAt(last: Long, days: Int): Long = last + days * DAY

    // الأيام الباقية بالتقويم: اليوم = 0، والسالب يعني متأخر
    fun daysLeft(last: Long, days: Int, now: Long): Int = dayDiff(now, dueAt(last, days))

    fun dayDiff(from: Long, to: Long): Int {
        fun midnight(t: Long): Calendar = Calendar.getInstance().apply {
            timeInMillis = t
            set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        return Math.round((midnight(to).timeInMillis - midnight(from).timeInMillis).toDouble() / DAY).toInt()
    }

    // هل ننبّه هسه؟ حان الموعد، ومر وقت كافي على آخر تنبيه
    fun shouldNotify(last: Long, days: Int, lastNote: Long, everyDays: Int, now: Long): Boolean {
        if (last <= 0L || days <= 0) return false
        if (daysLeft(last, days, now) > 0) return false
        // ساعة الجهاز رجعت للوراء: لا نبقى ساكتين للأبد
        if (lastNote > now) return true
        return lastNote < last || dayDiff(lastNote, now) >= everyDays
    }

    fun next10(now: Long): Long = Calendar.getInstance().apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 10); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        if (timeInMillis <= now) add(Calendar.DAY_OF_YEAR, 1)
    }.timeInMillis

    // ---- الدهن ----

    fun oilOn(c: Context): Boolean = p(c).getBoolean("oil_on", false)
    fun oilDays(c: Context): Int = p(c).getInt("oil_days", 30)
    fun oilLast(c: Context): Long = p(c).getLong("oil_last", 0L)

    fun setOilOn(c: Context, v: Boolean) {
        val e = p(c).edit().putBoolean("oil_on", v)
        if (v && oilLast(c) == 0L) e.putLong("oil_last", System.currentTimeMillis())
        e.apply()
        if (!v) cancel(c, ID_OIL)
        schedule(c)
    }

    fun setOilDays(c: Context, d: Int) {
        p(c).edit().putInt("oil_days", d.coerceIn(1, 365)).remove("oil_note").apply()
        cancel(c, ID_OIL)
    }

    fun setOilLast(c: Context, t: Long) {
        p(c).edit().putLong("oil_last", minOf(t, System.currentTimeMillis())).remove("oil_note").apply()
        cancel(c, ID_OIL)
    }

    // ---- النسخة الاحتياطية ----

    fun backupOn(c: Context): Boolean = p(c).getBoolean("bk_on", true)
    fun backupLast(c: Context): Long = p(c).getLong("bk_last", 0L)

    fun setBackupOn(c: Context, v: Boolean) {
        p(c).edit().putBoolean("bk_on", v).apply()
        if (!v) cancel(c, ID_BACKUP)
        schedule(c)
    }

    fun backupSaved(c: Context) {
        p(c).edit().putLong("bk_last", System.currentTimeMillis()).remove("bk_note").apply()
        cancel(c, ID_BACKUP)
    }

    // ما نزعج واحد ما عنده شي ينخسر
    private fun worthBackup(c: Context): Boolean =
        Store.addrCount(c) > 0 || Budget.entries(c).isNotEmpty() ||
            Budget.debts(c).isNotEmpty() || Blocked.count(c) > 0

    // ---- الفحص والتنبيه ----

    fun check(c0: Context) {
        val c = c0.applicationContext
        try {
            val now = System.currentTimeMillis()
            val s = p(c)
            if (oilOn(c) && shouldNotify(oilLast(c), oilDays(c), s.getLong("oil_note", 0L), 1, now)) {
                val late = -daysLeft(oilLast(c), oilDays(c), now)
                if (post(
                        c, ID_OIL, "🛢 وقت تبديل الدهن",
                        if (late <= 0) "اليوم موعد تبديل الدهن" else "تأخر " + days(late) + " عن موعده",
                        Intent(c, RemindActivity::class.java), true
                    )
                ) s.edit().putLong("oil_note", now).apply()
            }
            if (backupOn(c)) {
                // اللي ما حفظ أبداً: نحسب من أول مرة شفناه بيها
                var first = s.getLong("bk_first", 0L)
                if (first == 0L) {
                    first = now
                    s.edit().putLong("bk_first", now).apply()
                }
                val base = maxOf(backupLast(c), first)
                if (shouldNotify(base, BACKUP_DAYS, s.getLong("bk_note", 0L), BACKUP_AGAIN, now) && worthBackup(c)) {
                    if (post(
                            c, ID_BACKUP, "💾 احفظ نسخة من بياناتك",
                            "حتى ما تخسر العناوين والديون إذا ضاع الموبايل أو تبدّل",
                            Intent(c, SettingsActivity::class.java).putExtra("save_backup", true), false
                        )
                    ) s.edit().putLong("bk_note", now).apply()
                }
            }
        } catch (e: Exception) {
        }
        schedule(c)
    }

    fun days(n: Int): String = when {
        n == 1 -> "يوم واحد"
        n == 2 -> "يومين"
        n in 3..10 -> "$n أيام"
        else -> "$n يوم"
    }

    fun canNotify(c: Context): Boolean = try {
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).areNotificationsEnabled()
    } catch (e: Exception) {
        true
    }

    private fun cancel(c: Context, id: Int) {
        try {
            (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(id)
        } catch (e: Exception) {
        }
    }

    private fun post(c: Context, id: Int, title: String, text: String, open: Intent, oil: Boolean): Boolean {
        if (!canNotify(c)) return false
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CH, "التذكيرات", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val fl = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val b = Notification.Builder(c, CH)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(PendingIntent.getActivity(c, id, open, fl))
            .setAutoCancel(true)
        if (oil) {
            val done = PendingIntent.getBroadcast(
                c, id, Intent(c, RemindReceiver::class.java).setAction(RemindReceiver.OIL_DONE), fl
            )
            b.addAction(Notification.Action.Builder(null, "✅ بدّلته اليوم", done).build())
        }
        return try {
            nm.notify(id, b.build())
            true
        } catch (e: Exception) {
            false
        }
    }

    // منبّه غير دقيق: ما يحتاج صلاحية وما يصحّي الهاتف
    fun schedule(c: Context) {
        try {
            val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pi = PendingIntent.getBroadcast(
                c, 300, Intent(c, RemindReceiver::class.java).setAction(RemindReceiver.TICK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            if (oilOn(c) || backupOn(c)) am.set(AlarmManager.RTC, next10(System.currentTimeMillis()), pi)
            else am.cancel(pi)
        } catch (e: Exception) {
        }
    }
}

class RemindReceiver : BroadcastReceiver() {
    companion object {
        const val TICK = "com.aftercall.app.REMIND"
        const val OIL_DONE = "com.aftercall.app.OIL_DONE"
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            OIL_DONE -> {
                Remind.setOilLast(context, System.currentTimeMillis())
                android.widget.Toast.makeText(
                    context, "تمام، أذكّرك بعد " + Remind.days(Remind.oilDays(context)),
                    android.widget.Toast.LENGTH_LONG
                ).show()
                Remind.schedule(context)
            }
            TICK -> Remind.check(context)
        }
    }
}
