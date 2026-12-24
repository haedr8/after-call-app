#!/usr/bin/env bash
# اختبارات تكسير: الترقية، رفض الأذونات، الخط الكبير، الضغط، والملفات
# الخربانة. كل واحدة منها تمثّل شيئاً يحصل للمستخدم فعلاً ولم يكن
# مغطّى بأي اختبار قبل اليوم.
set -u

PKG=com.haulni.app
CLSPKG=com.aftercall.app
FAIL=0
SCREENS="MainActivity DialerActivity LogActivity BudgetActivity BlockedActivity SettingsActivity ContactsActivity RemindActivity"
SEED_OK=0

adb wait-for-device
adb root >/dev/null 2>&1 || true
sleep 5
echo "صلاحياتنا على الجهاز: $(adb shell id 2>&1 | tr -d '\r' | head -c 80)"
adb shell input keyevent 82 >/dev/null 2>&1
adb shell settings put global anr_show_background 0 >/dev/null 2>&1 || true
adb shell settings put global window_animation_scale 0 >/dev/null 2>&1 || true
adb shell settings put global transition_animation_scale 0 >/dev/null 2>&1 || true
adb shell settings put global animator_duration_scale 0 >/dev/null 2>&1 || true
mkdir -p shots

NEW=$(ls apk/*.apk 2>/dev/null | head -1)
OLD=$(ls oldapk/*.apk 2>/dev/null | head -1)

crashed() {  # crashed <وسم>
  local tag="$1"
  local cr
  cr=$(adb logcat -d 2>/dev/null | grep -aA 6 "FATAL EXCEPTION" | grep -a "$CLSPKG\|$PKG" | head -10 || true)
  if [ -n "$cr" ]; then
    echo "::error::انهيار أثناء $tag"
    echo "$cr" | sed 's/^/    /'
    FAIL=1
    return 0
  fi
  return 1
}

open_all() {  # open_all <وسم>  — يفتح كل شاشة ويتأكد أنها ظهرت
  local tag="$1" s top
  for s in $SCREENS; do
    adb shell am force-stop $PKG >/dev/null 2>&1
    adb shell am start -n "$PKG/$CLSPKG.$s" >/dev/null 2>&1
    sleep 3
    top=$(adb shell dumpsys activity activities 2>/dev/null | grep -m1 topResumedActivity || true)
    if ! echo "$top" | grep -qa "$s"; then
      echo "::warning::$tag: $s ما صارت الشاشة الفعالة"
    fi
  done
  crashed "$tag" || echo "    $tag: كل الشاشات فتحت بلا انهيار"
}

seed_data() {  # بيانات المستخدم التي يجب ألا تضيع بالترقية
  adb shell am force-stop $PKG >/dev/null 2>&1
  sleep 2
  local uid ctx
  # رقم مستخدم التطبيق: نأخذه من مجلده نفسه، ونتحقق أنه رقم فعلاً.
  # لو تُرك فارغاً صار chown بلا أثر وبقيت الملفات لـ root، فلا
  # يقرؤها التطبيق ويزيلها النظام عند الترقية — وهو ما حصل.
  # pm list packages -U يعمل بلا صلاحيات خاصة، بخلاف stat على /data/data
  uid=$(adb shell pm list packages -U 2>/dev/null | tr -d '\r' \
        | grep -m1 "package:$PKG " | sed 's/.*uid://' | tr -d ' \n')
  case "$uid" in ''|*[!0-9]*)
    uid=$(adb shell dumpsys package $PKG 2>/dev/null | tr -d '\r' \
          | grep -m1 -oE '(userId|appId)=[0-9]+' | cut -d= -f2) ;;
  esac
  case "$uid" in ''|*[!0-9]*)
    uid=$(adb shell stat -c %u /data/data/$PKG 2>/dev/null | tr -d '\r\n') ;;
  esac
  case "$uid" in ''|*[!0-9]*)
    echo "::warning::ما عرفت رقم مستخدم التطبيق؛ التعبئة غير ممكنة"
    echo "    من نحن: $(adb shell id 2>&1 | tr -d '\r' | head -c 80)"
    echo "    pm: $(adb shell pm list packages -U 2>&1 | tr -d '\r' | grep -m1 "$PKG" | head -c 120)"
    SEED_OK=0
    return 0 ;;
  esac
  ctx=$(adb shell stat -c %C /data/data/$PKG/shared_prefs 2>/dev/null | tr -d '\r\n')
  echo "    رقم مستخدم التطبيق: $uid"
  cat > /tmp/notes.xml <<'XML'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="700155711">bait abu ali - test address</string>
    <float name="700155711#lat" value="33.3152" />
    <float name="700155711#lon" value="44.3661" />
    <long name="700155711#at" value="1700000000000" />
</map>
XML
  cat > /tmp/budget.xml <<'XML'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <long name="2026-11-30" value="25000" />
</map>
XML
  adb shell mkdir -p /data/data/$PKG/shared_prefs >/dev/null 2>&1
  local f
  for f in notes budget; do
    adb push /tmp/$f.xml /sdcard/$f.xml >/dev/null 2>&1
    adb shell cp /sdcard/$f.xml /data/data/$PKG/shared_prefs/$f.xml >/dev/null 2>&1
    adb shell chown "$uid:$uid" /data/data/$PKG/shared_prefs/$f.xml >/dev/null 2>&1
    adb shell chmod 660 /data/data/$PKG/shared_prefs/$f.xml >/dev/null 2>&1
    [ -n "$ctx" ] && adb shell chcon "$ctx" /data/data/$PKG/shared_prefs/$f.xml >/dev/null 2>&1
  done
  # نتأكد من المحتوى ومن الملكية معاً: ملف بمحتوى صحيح لكن يملكه
  # root ليس بيانات مستخدم، والتطبيق لا يراه أصلاً.
  SEED_OK=1
  for f in notes budget; do
    if ! adb shell cat /data/data/$PKG/shared_prefs/$f.xml 2>/dev/null | grep -qa "name="; then
      SEED_OK=0
      echo "::warning::$f.xml ما انكتب"
    fi
    OWN=$(adb shell stat -c %u /data/data/$PKG/shared_prefs/$f.xml 2>/dev/null | tr -d '\r\n')
    if [ "$OWN" != "$uid" ]; then
      SEED_OK=0
      echo "::warning::$f.xml يملكه $OWN لا $uid، فالتطبيق لا يقرأه"
    fi
  done
  if [ "$SEED_OK" = "0" ]; then
    echo "::warning::تعذّرت تعبئة البيانات، فنتيجة الترقية غير حاسمة"
    echo "    uid=$uid ctx=$ctx"
    adb shell ls -laZ /data/data/$PKG/shared_prefs 2>&1 | sed 's/^/    /' | head -8
  else
    echo "    البيانات انكتبت قبل الترقية"
  fi
  echo "    uid الآن: $(adb shell dumpsys package $PKG 2>/dev/null | grep -m1 userId | tr -d '\r')"
  adb shell ls -la /data/data/$PKG/shared_prefs 2>&1 | sed 's/^/      /' | head -8
}

check_data() {  # هل نجت البيانات؟
  if [ "${SEED_OK:-0}" = "0" ]; then
    echo "::warning::ما نقدر نحكم على الترقية لأن التعبئة لم تنجح"
    return 0
  fi
  local n b
  n=$(adb shell cat /data/data/$PKG/shared_prefs/notes.xml 2>/dev/null | tr -d '\r')
  b=$(adb shell cat /data/data/$PKG/shared_prefs/budget.xml 2>/dev/null | tr -d '\r')
  if echo "$n" | grep -qa "bait abu ali" && echo "$n" | grep -qa "33.3152" \
     && echo "$b" | grep -qa "25000"; then
    echo "    البيانات نجت: العنوان وإحداثياته والمصروف"
    return 0
  fi
  if [ "${AFTER_INSTALL:-1}" = "1" ]; then
    echo "::error::التطبيق مسح بيانات المستخدم أول ما فتح بعد الترقية"
  else
    echo "::error::ضاعت بيانات المستخدم عند التثبيت نفسه"
  fi
  echo "    notes: $(echo "$n" | head -c 200)"
  echo "    budget: $(echo "$b" | head -c 120)"
  FAIL=1
  return 1
}

# ======================= ١. الترقية =======================
echo "===== UPGRADE ====="
if [ -z "$OLD" ]; then
  echo "::warning::ما لكيت النسخة القديمة؛ تخطّي اختبار الترقية"
else
  echo "    القديمة: $OLD"
  echo "    الجديدة: $NEW"
  # توقيع النسختين: اختلافه يمنع الترقية فوق بعضها
  for A in "$OLD" "$NEW"; do
    AS=$(ls "$ANDROID_HOME"/build-tools/*/apksigner 2>/dev/null | tail -1)
    SIG=""
    [ -n "$AS" ] && SIG=$("$AS" verify --print-certs "$A" 2>/dev/null | grep -m1 -i "SHA-256 digest" | sed 's/.*: //')
    [ -z "$SIG" ] && SIG=$(keytool -printcert -jarfile "$A" 2>/dev/null | grep -m1 "SHA256:" | tr -d ' ')
    AP=$(ls "$ANDROID_HOME"/build-tools/*/aapt2 2>/dev/null | tail -1)
    ID=""
    [ -n "$AP" ] && ID=$("$AP" dump packagename "$A" 2>/dev/null | tr -d '\r\n')
    echo "    $A -> حزمة=${ID:-؟} توقيع=${SIG:-؟}"
  done
  adb uninstall $PKG >/dev/null 2>&1 || true
  OUT=$(adb install -r -g "$OLD" 2>&1)
  echo "    تثبيت القديمة: $(echo "$OUT" | tr '\n' ' ' | head -c 200)"
  if ! echo "$OUT" | grep -qa "Success"; then
    echo "::error::ما انثبتت النسخة القديمة"
    FAIL=1
  else
    adb shell am start -n "$PKG/$CLSPKG.MainActivity" >/dev/null 2>&1
    sleep 6
    seed_data
    adb logcat -c >/dev/null 2>&1
    # الترقية فوق القديمة بلا إلغاء تثبيت، كما يحصل على كوكل بلاي.
    # ملاحظة: حالة خروج الأنبوب تأتي من آخر أمر فيه، فنلتقط المخرجات
    # ونفحصها بأنفسنا بدل الاعتماد على حالة الخروج.
    OUT=$(adb install -r -g "$NEW" 2>&1)
    echo "    تثبيت الجديدة فوقها: $(echo "$OUT" | tr '\n' ' ' | head -c 300)"
    if ! echo "$OUT" | grep -qa "Success"; then
      echo "::error::فشلت الترقية فوق النسخة القديمة"
      FAIL=1
    else
      # نفحص قبل أن نشغّل التطبيق: هذا يفصل بين «التثبيت مسحها»
      # و«التطبيق مسحها أول ما فتح»
      if adb shell cat /data/data/$PKG/shared_prefs/notes.xml 2>/dev/null | grep -qa "bait abu ali"; then
        echo "    بعد التثبيت وقبل التشغيل: البيانات موجودة"
        AFTER_INSTALL=1
      else
        echo "    بعد التثبيت وقبل التشغيل: البيانات مفقودة"
        AFTER_INSTALL=0
      fi
      echo "    uid بعد الترقية: $(adb shell dumpsys package $PKG 2>/dev/null | grep -m1 userId | tr -d '\r')"
      adb shell dumpsys package $PKG 2>/dev/null | grep -aE "firstInstallTime|lastUpdateTime|versionCode" | sed 's/^/      /' | head -4
      adb shell ls -la /data/data/$PKG/shared_prefs 2>&1 | sed 's/^/      /' | head -10
      adb shell ls -la /data/data/$PKG 2>&1 | sed 's/^/      /' | head -10
      adb shell am start -n "$PKG/$CLSPKG.MainActivity" >/dev/null 2>&1
      sleep 8
      adb exec-out screencap -p > shots/40-after-upgrade.png 2>/dev/null || true
      crashed "الترقية" || echo "    فتحت بعد الترقية بلا انهيار"
      check_data
      open_all "بعد الترقية"
    fi
  fi
fi

# نضمن أن الباقي يعمل على الجديدة
adb uninstall $PKG >/dev/null 2>&1 || true
adb install -r -g "$NEW" >/dev/null 2>&1
adb shell am start -n "$PKG/$CLSPKG.MainActivity" >/dev/null 2>&1
sleep 6

# ======================= ٢. رفض الأذونات =======================
# أكثر ما ينهار تطبيق أندرويد: إذن مرفوض ولم يُتوقّع رفضه.
echo "===== PERMISSIONS DENIED ====="
PERMS="android.permission.READ_CONTACTS android.permission.WRITE_CONTACTS
android.permission.READ_CALL_LOG android.permission.WRITE_CALL_LOG
android.permission.READ_PHONE_STATE android.permission.CALL_PHONE
android.permission.ACCESS_FINE_LOCATION android.permission.ACCESS_COARSE_LOCATION
android.permission.CAMERA android.permission.SEND_SMS"
for P in $PERMS; do
  adb shell pm revoke $PKG "$P" >/dev/null 2>&1 || true
done
adb logcat -c >/dev/null 2>&1
echo "    سحبنا كل الأذونات"
open_all "بكل الأذونات مرفوضة"
adb exec-out screencap -p > shots/41-no-permissions.png 2>/dev/null || true

# إذن واحد مرفوض في كل مرة: يكشف الشاشة التي تعتمد عليه بلا فحص
for P in android.permission.READ_CONTACTS android.permission.READ_CALL_LOG \
         android.permission.ACCESS_FINE_LOCATION; do
  for Q in $PERMS; do adb shell pm grant $PKG "$Q" >/dev/null 2>&1 || true; done
  adb shell pm revoke $PKG "$P" >/dev/null 2>&1 || true
  adb logcat -c >/dev/null 2>&1
  open_all "بلا ${P##*.}"
done
for Q in $PERMS; do adb shell pm grant $PKG "$Q" >/dev/null 2>&1 || true; done

# ======================= ٣. خط كبير وشاشة صغيرة =======================
echo "===== FONT AND SCREEN ====="
for FS in 1.3 1.5 2.0; do
  adb shell settings put system font_scale $FS >/dev/null 2>&1
  adb logcat -c >/dev/null 2>&1
  sleep 2
  open_all "خط $FS"
  adb shell am start -n "$PKG/$CLSPKG.MainActivity" >/dev/null 2>&1
  sleep 3
  adb exec-out screencap -p > "shots/42-font-$FS.png" 2>/dev/null || true
done
adb shell settings put system font_scale 1.0 >/dev/null 2>&1

# شاشة صغيرة وكثافة عالية: أسوأ تركيبة على التصاميم
ORIG_SIZE=$(adb shell wm size 2>/dev/null | tr -d '\r' | head -1)
ORIG_DEN=$(adb shell wm density 2>/dev/null | tr -d '\r' | head -1)
echo "    الأصل: $ORIG_SIZE / $ORIG_DEN"
adb shell wm size 720x1280 >/dev/null 2>&1
adb shell wm density 320 >/dev/null 2>&1
sleep 3
adb logcat -c >/dev/null 2>&1
open_all "شاشة صغيرة"
adb shell am start -n "$PKG/$CLSPKG.MainActivity" >/dev/null 2>&1
sleep 3
adb exec-out screencap -p > shots/43-small-screen.png 2>/dev/null || true
adb shell wm size reset >/dev/null 2>&1
adb shell wm density reset >/dev/null 2>&1
sleep 3

# ======================= ٤. ضغط حقيقي =======================
# المستخدم اشتكى من بطء السجل. كنا نقيسه فاضياً، وهذا لا يشبه هاتفه.
echo "===== STRESS ====="
echo "    نحشي جهات اتصال وسجل مكالمات…"
CONTACTS=400
CALLS=600
{
  for i in $(seq 1 $CALLS); do
    echo "content insert --uri content://call_log/calls" \
         "--bind number:s:077${i}0155711 --bind date:l:17600000000${i}" \
         "--bind duration:l:$((i % 300)) --bind type:i:$((i % 3 + 1))"
  done
} > /tmp/calls.sh
adb push /tmp/calls.sh /data/local/tmp/calls.sh >/dev/null 2>&1
adb shell sh /data/local/tmp/calls.sh >/dev/null 2>&1
{
  for i in $(seq 1 $CONTACTS); do
    echo "content insert --uri content://com.android.contacts/raw_contacts --bind account_type:s:null --bind account_name:s:null"
  done
} > /tmp/cts.sh
adb push /tmp/cts.sh /data/local/tmp/cts.sh >/dev/null 2>&1
adb shell sh /data/local/tmp/cts.sh >/dev/null 2>&1
NC=$(adb shell content query --uri content://call_log/calls --projection _id 2>/dev/null | grep -ac "Row:" || echo 0)
echo "    بالسجل الآن: $NC مكالمة"

adb logcat -c >/dev/null 2>&1
measure() {
  local S="$1" BEST=999999 T i
  for i in 1 2 3; do
    adb shell am force-stop $PKG >/dev/null 2>&1
    sleep 2
    T=$(adb shell am start -W -n "$PKG/$CLSPKG.$S" 2>/dev/null | grep -a "^TotalTime:" | awk '{print $2}' | tr -d '\r')
    case "$T" in ''|*[!0-9]*) continue ;; esac
    [ "$T" -lt "$BEST" ] && BEST="$T"
  done
  echo "$BEST"
}
T_LOG=$(measure LogActivity)
T_CON=$(measure ContactsActivity)
echo "    السجل مع $NC مكالمة: ${T_LOG}ms"
echo "    جهات الاتصال: ${T_CON}ms"
LIMIT=6000
if [ "$T_LOG" -gt "$LIMIT" ] 2>/dev/null; then
  echo "::error::السجل بطيء تحت الضغط: ${T_LOG}ms"
  FAIL=1
fi
if [ "$T_CON" -gt "$LIMIT" ] 2>/dev/null; then
  echo "::error::جهات الاتصال بطيئة تحت الضغط: ${T_CON}ms"
  FAIL=1
fi
adb shell am start -n "$PKG/$CLSPKG.LogActivity" >/dev/null 2>&1
sleep 5
adb exec-out screencap -p > shots/44-stress-log.png 2>/dev/null || true
# التمرير تحت الضغط: هنا يظهر التعليق إن وُجد
for i in 1 2 3 4 5 6; do adb shell input swipe 540 1500 540 500 200 >/dev/null 2>&1; done
sleep 2
crashed "التمرير تحت الضغط" || echo "    التمرير تحت الضغط سليم"
ANR=$(adb logcat -d 2>/dev/null | grep -a "ANR in $PKG" | head -3 || true)
if [ -n "$ANR" ]; then
  echo "::error::التطبيق تعلّق تحت الضغط"
  echo "$ANR" | sed 's/^/    /'
  FAIL=1
fi

# ======================= ٥. ملفات خربانة =======================
# ملف إعدادات تالف يجب أن يُتجاهل، لا أن يمنع التطبيق من الفتح.
echo "===== CORRUPT FILES ====="
UID9=$(adb shell stat -c %u /data/data/$PKG 2>/dev/null | tr -d '\r\n')
CTX9=$(adb shell stat -c %C /data/data/$PKG/shared_prefs 2>/dev/null | tr -d '\r\n')
adb shell am force-stop $PKG >/dev/null 2>&1
sleep 2
printf 'this is not xml at all <<<>>> %%%%%%' > /tmp/bad.xml
for F in settings notes budget blocked; do
  adb push /tmp/bad.xml /sdcard/bad.xml >/dev/null 2>&1
  adb shell cp /sdcard/bad.xml /data/data/$PKG/shared_prefs/$F.xml >/dev/null 2>&1
  adb shell chown "$UID9:$UID9" /data/data/$PKG/shared_prefs/$F.xml >/dev/null 2>&1
  [ -n "$CTX9" ] && adb shell chcon "$CTX9" /data/data/$PKG/shared_prefs/$F.xml >/dev/null 2>&1
done
adb logcat -c >/dev/null 2>&1
open_all "بملفات إعدادات تالفة"
adb exec-out screencap -p > shots/45-corrupt-prefs.png 2>/dev/null || true

echo "===== النتيجة ====="
if [ "$FAIL" = "1" ]; then
  echo "فشل"
  exit 1
fi
echo "نجح"
