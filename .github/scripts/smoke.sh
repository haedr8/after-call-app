#!/usr/bin/env bash
# اختبار سريع يشتغل على أكثر من نسخة أندرويد، وأهمها أقدم نسخة يدعمها
# التطبيق (أندرويد ٨). يفتح كل شاشة، يقيس السرعة، يضرب التطبيق بضغطات
# عشوائية، ويفشل إذا انهار أو تعلّق أو صار بطيئاً.
set -u

PKG=com.haulni.app
CLSPKG=com.aftercall.app
FAIL=0
API=$(adb shell getprop ro.build.version.sdk 2>/dev/null | tr -d '\r\n')
echo "===== أندرويد API $API ====="

adb wait-for-device
adb root >/dev/null 2>&1 || true
sleep 3
adb shell input keyevent 82 >/dev/null 2>&1
adb shell input keyevent 3 >/dev/null 2>&1

APKF=$(ls apk/*.apk 2>/dev/null | head -1)
if [ -z "$APKF" ]; then echo "::error::ما لكيت ملف APK"; exit 1; fi
echo "    نُثبّت: $APKF"
if ! adb install -r -g "$APKF" 2>&1 | tail -2; then
  echo "::error::فشل تثبيت التطبيق على أندرويد $API"
  exit 1
fi

# تقليل ضجيج نوافذ «لا يستجيب» من تطبيقات النظام على المحاكي البطيء
adb shell settings put global anr_show_background 0 >/dev/null 2>&1 || true
adb shell settings put global window_animation_scale 0 >/dev/null 2>&1 || true
adb shell settings put global transition_animation_scale 0 >/dev/null 2>&1 || true
adb shell settings put global animator_duration_scale 0 >/dev/null 2>&1 || true
sleep 20
adb logcat -c >/dev/null 2>&1

mkdir -p shots

# ============ كل شاشة تفتح بلا انهيار ============
echo "===== SCREENS ====="
SCREENS="MainActivity DialerActivity LogActivity BudgetActivity BlockedActivity SettingsActivity ContactsActivity RemindActivity"
for S in $SCREENS; do
  adb shell am force-stop $PKG >/dev/null 2>&1
  OUT=$(adb shell am start -W -n "$PKG/$CLSPKG.$S" 2>&1)
  sleep 3
  TOP=$(adb shell dumpsys activity activities 2>/dev/null | grep -m1 topResumedActivity || true)
  if echo "$OUT" | grep -qa "Error\|does not exist"; then
    echo "::error::$S ما فتحت على أندرويد $API"
    echo "$OUT" | head -3 | sed 's/^/    /'
    FAIL=1
  elif echo "$TOP" | grep -qa "$S"; then
    echo "    $S فتحت"
  else
    echo "::warning::$S فتحت لكن ما صارت الشاشة الفعالة على أندرويد $API"
  fi
done
adb exec-out screencap -p > "shots/api$API-main.png" 2>/dev/null || true

# ============ حارس السرعة ============
# المستخدم اشتكى سابقاً من بطء سجل المكالمات، فنقيس كل بناء ونفشل إذا
# رجع البطء. القياس على محاكي بلا تسريع، فالحدود مريحة عمداً.
echo "===== SPEED ====="
LIMIT_MAIN=4000
LIMIT_LOG=4000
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
T_MAIN=$(measure MainActivity)
T_LOG=$(measure LogActivity)
echo "    فتح التطبيق: ${T_MAIN}ms (الحد ${LIMIT_MAIN})"
echo "    فتح السجل:   ${T_LOG}ms (الحد ${LIMIT_LOG})"
if [ "$T_MAIN" -gt "$LIMIT_MAIN" ] 2>/dev/null; then
  echo "::error::فتح التطبيق صار بطيئاً على أندرويد $API: ${T_MAIN}ms"
  FAIL=1
fi
if [ "$T_LOG" -gt "$LIMIT_LOG" ] 2>/dev/null; then
  echo "::error::فتح سجل المكالمات صار بطيئاً على أندرويد $API: ${T_LOG}ms"
  FAIL=1
fi

# ============ ضغطات عشوائية ============
# تدور على الانهيارات النادرة التي لا يفكر بها أحد. محصورة بتطبيقنا فقط.
echo "===== MONKEY ====="
adb logcat -c >/dev/null 2>&1
adb shell am force-stop $PKG >/dev/null 2>&1
adb shell am start -n "$PKG/$CLSPKG.MainActivity" >/dev/null 2>&1
sleep 4
MOUT=$(adb shell monkey -p $PKG \
  --pct-syskeys 0 --pct-majornav 5 --pct-anyevent 0 \
  --ignore-timeouts --ignore-security-exceptions \
  --throttle 120 -s 20261130 -v 2500 2>&1 | tail -25)
echo "$MOUT" | grep -aE "Events injected|CRASH|ANR|Monkey finished|aborted" | sed 's/^/    /'
if echo "$MOUT" | grep -qaE "// CRASH|// NOT RESPONDING"; then
  echo "::error::انهيار أثناء الضغطات العشوائية على أندرويد $API"
  echo "$MOUT" | sed 's/^/    /'
  FAIL=1
else
  echo "نجا من الضغطات العشوائية"
fi
adb exec-out screencap -p > "shots/api$API-after-monkey.png" 2>/dev/null || true

# ============ انهيارات بالسجل ============
echo "===== CRASHES ====="
CR=$(adb logcat -d 2>/dev/null | grep -aA 6 "FATAL EXCEPTION" | grep -a "$CLSPKG\|$PKG" | head -12 || true)
if [ -n "$CR" ]; then
  echo "::error::انهيار بسجل النظام على أندرويد $API"
  echo "$CR" | sed 's/^/    /'
  FAIL=1
else
  echo "لا انهيارات"
fi
ANR=$(adb logcat -d 2>/dev/null | grep -a "ANR in $PKG" | head -3 || true)
if [ -n "$ANR" ]; then
  echo "::error::التطبيق تعلّق على أندرويد $API"
  echo "$ANR" | sed 's/^/    /'
  FAIL=1
fi

echo "===== النتيجة على أندرويد $API ====="
if [ "$FAIL" = "1" ]; then
  echo "فشل"
  exit 1
fi
echo "نجح"
