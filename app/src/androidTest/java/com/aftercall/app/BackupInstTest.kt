package com.aftercall.app

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

// النسخ الاحتياطي على أندرويد حقيقي: نكتب بيانات، نأخذ نسخة، نمسح كل
// شيء، نستعيد، ثم نقارن حرفاً بحرف. هذا هو الاختبار الذي لا يغني عنه
// شيء، لأن فقدان النسخة يعني فقدان بيانات المستخدم.
@RunWith(AndroidJUnit4::class)
class BackupInstTest {

    private val ctx: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val STORES = listOf("settings", "notes", "budget", "blocked", "dtmf", "remind")

    private fun wipe() {
        for (s in STORES) {
            ctx.getSharedPreferences(s, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    @Before
    fun clean() = wipe()

    @Test
    fun roundTripKeepsEveryValueAndType() {
        val settings = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
        settings.edit()
            .putBoolean("intercept", false)
            .putString("theme_mode", Night.DARK)
            .putInt("some_int", -42)
            .putLong("some_long", 9_876_543_210L)
            .putFloat("sun_lat", 33.3152f)
            .putFloat("sun_lon", 44.3661f)
            .putStringSet("some_set", linkedSetOf("أ", "ب", "ج"))
            .commit()

        val notes = ctx.getSharedPreferences("notes", Context.MODE_PRIVATE)
        notes.edit()
            .putString("700155711", "بيت أبو علي، قرب الجامع")
            .putFloat("700155711#lat", 33.31f)
            .putFloat("700155711#lon", 44.36f)
            .putLong("700155711#at", 1_700_000_000_000L)
            .commit()

        ctx.getSharedPreferences("budget", Context.MODE_PRIVATE).edit()
            .putLong("2026-11-30", 25_000L).commit()
        ctx.getSharedPreferences("blocked", Context.MODE_PRIVATE).edit()
            .putString("700155712", "07700155712|مزعج|1700000000000")
            .putBoolean(Blocked.KEY_HIDE_UNKNOWN, true)
            .commit()

        val seq = "[{\"name\":\"البنك\",\"seq\":\"1,2,3#\"}]"
        ctx.getSharedPreferences("dtmf", Context.MODE_PRIVATE).edit().putString("saved", seq).commit()
        ctx.getSharedPreferences("remind", Context.MODE_PRIVATE).edit()
            .putBoolean("oil_on", true).putInt("oil_days", 45).putLong("oil_last", 1_700_000_000_000L).commit()

        val text = Backup.export(ctx)
        assertTrue("النسخة فارغة", text.length > 100)

        wipe()
        assertEquals("", settings.getString("theme_mode", ""))

        val r = Backup.import(ctx, text)
        assertTrue("الاستعادة فشلت: " + r.message, r.ok)

        // الإعدادات بكل أنواعها
        assertFalse(settings.getBoolean("intercept", true))
        assertEquals(Night.DARK, settings.getString("theme_mode", ""))
        assertEquals(-42, settings.getInt("some_int", 0))
        assertEquals(9_876_543_210L, settings.getLong("some_long", 0L))
        assertEquals(33.3152f, settings.getFloat("sun_lat", 0f), 0.0001f)
        assertEquals(44.3661f, settings.getFloat("sun_lon", 0f), 0.0001f)
        assertEquals(
            linkedSetOf("أ", "ب", "ج"),
            settings.getStringSet("some_set", emptySet())
        )

        // سلاسل المجيب الآلي والتذكيرات: كانت السلاسل ناقصة من النسخة
        assertEquals(seq, ctx.getSharedPreferences("dtmf", Context.MODE_PRIVATE).getString("saved", ""))
        assertTrue(Remind.oilOn(ctx))
        assertEquals(45, Remind.oilDays(ctx))
        assertEquals(1_700_000_000_000L, Remind.oilLast(ctx))

        // العنوان بنصّه العربي وإحداثياته
        assertEquals("بيت أبو علي، قرب الجامع", notes.getString("700155711", ""))
        assertEquals(33.31f, notes.getFloat("700155711#lat", 0f), 0.0001f)
        assertEquals(1_700_000_000_000L, notes.getLong("700155711#at", 0L))

        // المصاريف والمحظورين
        assertEquals(
            25_000L,
            ctx.getSharedPreferences("budget", Context.MODE_PRIVATE).getLong("2026-11-30", 0L)
        )
        assertTrue(Blocked.isBlocked(ctx, "07700155712"))
        assertTrue(Blocked.hideUnknown(ctx))
    }

    @Test
    fun arabicTextSurvivesExactly() {
        val n = ctx.getSharedPreferences("notes", Context.MODE_PRIVATE)
        val hard = "حيّ الجامعة — بناية ٧، طابق ٣ \"الباب الأزرق\"\nخلف المدرسة\t٠٧٧٠"
        n.edit().putString("700000001", hard).commit()
        val text = Backup.export(ctx)
        wipe()
        assertTrue(Backup.import(ctx, text).ok)
        assertEquals(hard, n.getString("700000001", ""))
    }

    @Test
    fun aForeignOrBrokenFileIsRefusedAndChangesNothing() {
        val s = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
        s.edit().putString("theme_mode", Night.LIGHT).commit()

        assertFalse(Backup.import(ctx, "ليس ملف جيسون أصلاً").ok)
        assertFalse(Backup.import(ctx, "{\"app\":\"shay-thani\",\"stores\":{}}").ok)
        assertFalse(Backup.import(ctx, "{\"app\":\"haulni\",\"v\":99,\"stores\":{}}").ok)
        assertFalse(Backup.import(ctx, "{\"app\":\"haulni\",\"v\":1}").ok)

        // بعد كل هذا الرفض يجب أن تبقى البيانات كما هي
        assertEquals(Night.LIGHT, s.getString("theme_mode", ""))
    }

    @Test
    fun anEmptyBackupIsRefusedSoItCannotWipeEverything() {
        val s = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
        s.edit().putString("theme_mode", Night.DARK).commit()
        val r = Backup.import(ctx, "{\"app\":\"haulni\",\"v\":1,\"stores\":{\"settings\":{}}}")
        assertFalse("نسخة فارغة يجب أن تُرفض", r.ok)
        assertEquals(Night.DARK, s.getString("theme_mode", ""))
    }

    @Test
    fun theFileNameIsUsable() {
        val n = Backup.fileName()
        assertTrue(n.endsWith("." + Backup.EXT))
        for (bad in listOf('/', '\\', ':', '*', '?', '<', '>', '|')) {
            assertFalse("اسم الملف فيه $bad", n.contains(bad))
        }
    }
}
