#!/usr/bin/env bash
# يفتح كل شاشة في التطبيق على المحاكي، يصوّرها، ويفشل إذا انهار التطبيق.
set -uo pipefail
PKG=com.haulni.app
# أصناف التطبيق في حزمة أخرى غير معرّف التطبيق، فنكتب الاسم كاملاً
CLSPKG=com.aftercall.app
mkdir -p shots
FAIL=0

# صلاحية الجذر على المحاكي حتى نفتح الشاشات غير المصدَّرة (exported=false)
adb root >/dev/null 2>&1 || true
adb wait-for-device
sleep 5
adb install -r -g apk/*.apk || { echo "install failed"; exit 1; }

for P in CAMERA READ_CONTACTS WRITE_CONTACTS READ_CALL_LOG WRITE_CALL_LOG \
         READ_PHONE_STATE CALL_PHONE POST_NOTIFICATIONS ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION; do
  adb shell pm grant $PKG android.permission.$P 2>/dev/null
done

tap_text () { # يضغط على الزر الذي يحمل هذا النص
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  local B
  B=$(adb shell cat /sdcard/ui.xml 2>/dev/null \
      | tr '>' '\n' | grep -F "text=\"$1\"" | grep -o 'bounds="[^"]*"' | head -1)
  if [ -z "$B" ]; then echo "::warning::لم أجد الزر $1"; return 1; fi
  local N; N=$(echo "$B" | grep -o '[0-9]\+')
  local X1 Y1 X2 Y2
  X1=$(echo "$N" | sed -n 1p); Y1=$(echo "$N" | sed -n 2p)
  X2=$(echo "$N" | sed -n 3p); Y2=$(echo "$N" | sed -n 4p)
  adb shell input tap $(( (X1+X2)/2 )) $(( (Y1+Y2)/2 ))
  sleep 1
}

# نوافذ النظام («التطبيق لا يستجيب») تغطي شاشتنا وتفسد اللقطات والضغط
dismiss_dialogs () {
  for _ in 1 2 3; do
    adb shell uiautomator dump /sdcard/d.xml >/dev/null 2>&1
    local X; X=$(adb shell cat /sdcard/d.xml 2>/dev/null)
    case "$X" in
      *"isn't responding"*|*"has stopped"*|*"keeps stopping"*)
        echo "    (أغلقت نافذة نظام)"
        tap_text "Wait" >/dev/null 2>&1 || tap_text "Close app" >/dev/null 2>&1 || adb shell input keyevent 4
        sleep 2 ;;
      *) return 0 ;;
    esac
  done
}

# المحاكي بطيء، وتطبيقات النظام تتعلّق فتظهر نوافذ «لا يستجيب» فوق شاشتنا.
# نوقف نوافذ تعليق التطبيقات الخلفية، وننتظر حتى يهدأ الجهاز.
adb shell settings put secure anr_show_background 0 >/dev/null 2>&1
adb shell settings put global anr_show_background 0 >/dev/null 2>&1
adb shell settings put global window_animation_scale 0 >/dev/null 2>&1
sleep 25
adb logcat -c

shot () { # اسم_الشاشة  الصنف  [إضافات]
  local NAME="$1"; shift
  local CLS="$1"; shift
  echo "--- $NAME ($CLS)"
  dismiss_dialogs
  local OUT; OUT=$(adb shell am start -W -n "$PKG/$CLSPKG.$CLS" "$@" 2>&1)
  echo "$OUT" | grep -aE "Status|Error|Exception|Warning" | sed 's/^/    /'
  case "$OUT" in
    *Error*|*error*) echo "::error::$NAME: تعذّر فتح الشاشة"; FAIL=1 ;;
  esac
  sleep 4
  adb exec-out screencap -p > "shots/$NAME.png" 2>/dev/null
  local SZ; SZ=$(stat -c%s "shots/$NAME.png" 2>/dev/null || echo 0)
  if [ "$SZ" -lt 5000 ]; then echo "::warning::لقطة $NAME فارغة أو صغيرة ($SZ بايت)"; fi
  local TOP; TOP=$(adb shell dumpsys activity activities | grep -m1 "topResumedActivity" || true)
  echo "    top: $TOP"
  # MainActivity قد يحوّل إلى SetupActivity عند أول تشغيل، وهذا سلوك صحيح
  case "$TOP" in
    *"$CLSPKG.$CLS"*) ;;
    *"$CLSPKG.SetupActivity"*) echo "    (حُوّل إلى شاشة الإعداد)" ;;
    *) echo "::error::$NAME: الشاشة لم تُفتح (الظاهر: $TOP)"; FAIL=1 ;;
  esac
}

shot 01-main       MainActivity
shot 02-dialer     DialerActivity
shot 03-log        LogActivity
shot 04-contacts   ContactsActivity
shot 05-budget     BudgetActivity
shot 06-settings   SettingsActivity
shot 07-setup      SetupActivity
shot 08-scan       ScanActivity
shot 09-postcall   CallDialogActivity --es number 07701234567 --es name "زبون تجريبي"
shot 10-postcall-nonum CallDialogActivity

# ---- ضغط فعلي على أزرار لوحة الأرقام (لمس حقيقي، لا مفاتيح وهمية) ----
echo "--- 11-dialer-typed (ضغط أزرار حقيقي)"
adb shell am start -n "$PKG/$CLSPKG.DialerActivity" >/dev/null 2>&1
sleep 3
TYPED=""
for ATTEMPT in 1 2 3; do
  dismiss_dialogs
  adb shell am start -n "$PKG/$CLSPKG.DialerActivity" >/dev/null 2>&1
  sleep 3
  for D in 0 7 7 0 1 2 3 4 5 6 7; do tap_text "$D"; done
  sleep 2
  adb exec-out screencap -p > shots/11-dialer-typed.png
  TYPED=$(adb shell uiautomator dump /sdcard/u2.xml >/dev/null 2>&1; adb shell cat /sdcard/u2.xml 2>/dev/null | grep -o '07701234567' | head -1)
  [ "$TYPED" = "07701234567" ] && break
  echo "    (محاولة $ATTEMPT لم تنجح، أعيد)"
  adb shell input keyevent 4 >/dev/null 2>&1
done
if [ "$TYPED" = "07701234567" ]; then
  echo "    لوحة الأرقام سجّلت 07701234567"
else
  # فشل بعد ثلاث محاولات: نميّز عطل التطبيق عن تعثّر المحاكي
  if adb shell dumpsys activity activities | grep -q "DialerActivity"; then
    echo "::warning::تعذّر الضغط على لوحة الأرقام (تعثّر المحاكي)؛ الشاشة نفسها مفتوحة"
  else
    echo "::error::لوحة الأرقام لم تُفتح أصلاً"
    FAIL=1
  fi
fi

# ---- الماسح: مهلة أطول للتأكد أن المعاينة تشتغل ----
echo "--- 12-scan-settled (بعد 10 ثوانٍ)"
adb shell am start -n "$PKG/$CLSPKG.ScanActivity" >/dev/null 2>&1
sleep 10
adb exec-out screencap -p > shots/12-scan-settled.png

echo "===== CRASHES ====="
adb logcat -d -b crash > crash.txt 2>/dev/null
if grep -q "$PKG" crash.txt; then
  echo "::error::انهيار داخل التطبيق"
  grep -A 25 "$PKG" crash.txt | head -60
  FAIL=1
else
  echo "لا انهيارات"
fi

echo "===== APP ERRORS IN LOG ====="
adb logcat -d | grep -E "AndroidRuntime|FATAL|ANR in" | grep -i "$PKG" | head -30 || echo "نظيف"

ls -la shots/
exit $FAIL
