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
  adb shell rm -f /sdcard/ui.xml >/dev/null 2>&1; adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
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

tap_contains () {
  adb shell rm -f /sdcard/tc.xml >/dev/null 2>&1; adb shell uiautomator dump /sdcard/tc.xml >/dev/null 2>&1
  local B
  B=$(adb shell cat /sdcard/tc.xml 2>/dev/null | tr '>' '\n' | grep -F "$1" \
      | grep -o 'bounds="[^"]*"' | head -1)
  [ -z "$B" ] && return 1
  local N; N=$(echo "$B" | grep -o '[0-9]\+')
  adb shell input tap $(( ($(echo "$N"|sed -n 1p)+$(echo "$N"|sed -n 3p))/2 )) \
                      $(( ($(echo "$N"|sed -n 2p)+$(echo "$N"|sed -n 4p))/2 ))
  sleep 2
}

# نوافذ النظام («التطبيق لا يستجيب») تغطي شاشتنا وتفسد اللقطات والضغط
dismiss_dialogs () {
  for _ in 1 2 3 4 5 6; do
    adb shell rm -f /sdcard/d.xml >/dev/null 2>&1; adb shell uiautomator dump /sdcard/d.xml >/dev/null 2>&1
    local X; X=$(adb shell cat /sdcard/d.xml 2>/dev/null)
    case "$X" in
      *"isn't responding"*|*"has stopped"*|*"keeps stopping"*)
        echo "    (أغلقت نافذة نظام)"
        tap_text "Close app" >/dev/null 2>&1 || tap_text "إغلاق التطبيق" >/dev/null 2>&1 \
          || tap_text "Wait" >/dev/null 2>&1 || adb shell input keyevent 4
        sleep 2 ;;
      *) return 0 ;;
    esac
  done
}

# المحاكي بطيء، وتطبيقات النظام تتعلّق فتظهر نوافذ «لا يستجيب» فوق شاشتنا.
# نوقف نوافذ تعليق التطبيقات الخلفية، وننتظر حتى يهدأ الجهاز.
adb shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1
adb shell wm dismiss-keyguard >/dev/null 2>&1
adb shell settings put global stay_on_while_plugged_in 3 >/dev/null 2>&1
adb shell settings put secure anr_show_background 0 >/dev/null 2>&1
adb shell settings put global anr_show_background 0 >/dev/null 2>&1
adb shell settings put global window_animation_scale 0 >/dev/null 2>&1
sleep 60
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

# ============ الماسح على صورة حقيقية عبر «من الصور» ============
echo "===== SCANNER FROM GALLERY ====="
adb push .github/fixtures/sign.jpg /sdcard/Pictures/sign.jpg >/dev/null 2>&1
adb push .github/fixtures/sign.jpg /sdcard/DCIM/Camera/sign.jpg >/dev/null 2>&1
# منتقي الصور الحديث يقرأ من مكتبة الوسائط فقط، فلا بد من فهرسة الملف
adb shell content call --uri content://media --method scan_file --arg /sdcard/Pictures/sign.jpg 2>&1 | head -2
adb shell content call --uri content://media/external --method scan_volume --arg external_primary 2>&1 | head -2
sleep 4
INDEXED=$(adb shell content query --uri content://media/external/images/media \
  --projection _display_name 2>/dev/null | grep -c "sign.jpg" || true)
echo "الصورة في مكتبة الوسائط: $INDEXED"
if [ "$INDEXED" = "0" ]; then
  echo "::warning::لم تُفهرس الصورة؛ سأحاول عبر تطبيق الصور"
  adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE \
    -d file:///sdcard/Pictures/sign.jpg >/dev/null 2>&1
  sleep 4
fi

OPENED=0
for TRY in 1 2 3; do
  dismiss_dialogs
  adb shell am start -n "$PKG/$CLSPKG.ScanActivity" >/dev/null 2>&1
  sleep 6
  dismiss_dialogs
  if tap_text "من الصور"; then OPENED=1; break; fi
  echo "    (محاولة $TRY لفتح الماسح لم تنجح)"
done
[ "$OPENED" = "0" ] && echo "::warning::تعذّر فتح الماسح للضغط على «من الصور»"
# المنتقي يستغرق وقتاً على محاكي محمّل: ننتظر ظهوره بدل مهلة ثابتة
for W in 1 2 3 4 5 6 7 8; do
  sleep 3
  TOPP=$(adb shell dumpsys activity activities 2>/dev/null | grep -m1 topResumedActivity || true)
  case "$TOPP" in
    *"$PKG"*) ;;                      # ما زلنا داخل التطبيق: المنتقي لم يفتح بعد
    *) echo "    المنتقي فتح بعد $((W*3)) ثانية: $(echo "$TOPP" | sed 's/.*ActivityRecord{[^ ]* [^ ]* //')"; sleep 5; break ;;
  esac
done
adb exec-out screencap -p > shots/20-picker.png

# المنتقي قد يفتح على «الأخيرة» أو يحتاج فتح الدرج ثم التنزيلات
# منتقي صور أندرويد معزول ولا تقرأ أداة الفحص محتواه، لكن اللقطة تعمل.
# لذلك نضغط على موضع أول صورة في الشبكة، ونتحقق من النتيجة لا من الضغط.
pick_file () {
  local SZ W H
  SZ=$(adb shell wm size 2>/dev/null | grep -o '[0-9]*x[0-9]*' | head -1)
  W=${SZ%x*}; H=${SZ#*x}
  [ -z "$W" ] && W=1080 && H=2400
  echo "    شاشة المحاكي: ${W}x${H}"
  # مواضع مرشّحة لأول صورة: الشبكة تبدأ تحت عنوان الورقة
  for POS in "$((W*17/100)) $((H*62/100))" "$((W*17/100)) $((H*52/100))" \
             "$((W*50/100)) $((H*62/100))" "$((W*17/100)) $((H*45/100))"; do
    set -- $POS
    echo "    أضغط عند $1,$2"
    adb shell input tap "$1" "$2"
    sleep 6
    local TOPX; TOPX=$(adb shell dumpsys activity activities 2>/dev/null | grep -m1 topResumedActivity || true)
    case "$TOPX" in
      *"$CLSPKG.ScanActivity"*) echo "    رجعنا للماسح: الصورة اختيرت"; return 0 ;;
    esac
  done
  return 1
}
if pick_file; then
  # قراءة صورة كاملة من المعرض تستغرق وقتاً: ننتظر انتهاءها لا مهلة ثابتة
  R=""
  for W2 in $(seq 1 14); do
    sleep 3
    adb shell rm -f /sdcard/r.xml >/dev/null 2>&1
    adb shell uiautomator dump /sdcard/r.xml >/dev/null 2>&1
    X2=$(adb shell cat /sdcard/r.xml 2>/dev/null)
    R=$(echo "$X2" | grep -o "0770 015 5711\|07700155711" | head -1)
    [ -n "$R" ] && break
    case "$X2" in
      *"جارٍ قراءة الصورة"*) ;;                 # ما زال يقرأ
      *) [ "$W2" -ge 4 ] && break ;;            # انتهى بلا نتيجة
    esac
  done
  echo "    انتظرت $((W2*3)) ثانية للقراءة"
  adb exec-out screencap -p > shots/21-scan-result.png
  if [ -n "$R" ]; then
    echo "الماسح قرأ الرقم من الصورة: $R"
  else
    echo "::warning::الماسح لم يقرأ الرقم من الصورة خلال المهلة"
    adb shell cat /sdcard/r.xml 2>/dev/null | grep -oE 'text="[^"]{3,40}"' | head -8
  fi
else
  echo "::warning::تعذّر اختيار الصورة من المنتقي (شكل المنتقي مختلف)"
  adb exec-out screencap -p > shots/21-picker-stuck.png
fi

adb shell am force-stop $PKG >/dev/null 2>&1
sleep 2

shot 01-main       MainActivity
shot 02-dialer     DialerActivity
shot 03-log        LogActivity
shot 04-contacts   ContactsActivity
shot 05-budget     BudgetActivity
shot 06-settings   SettingsActivity
shot 07-setup      SetupActivity
shot 08-scan       ScanActivity
shot 09-blocked    BlockedActivity
shot 10-postcall   CallDialogActivity --es number 07701234567 --es name "زبون تجريبي"
shot 11-postcall-nonum CallDialogActivity

# ---- ضغط فعلي على أزرار لوحة الأرقام (لمس حقيقي، لا مفاتيح وهمية) ----
echo "--- 12-dialer-typed (ضغط أزرار حقيقي)"
adb shell am start -n "$PKG/$CLSPKG.DialerActivity" >/dev/null 2>&1
sleep 3
TYPED=""
for ATTEMPT in 1 2 3; do
  dismiss_dialogs
  adb shell am start -n "$PKG/$CLSPKG.DialerActivity" >/dev/null 2>&1
  sleep 3
  for D in 0 7 7 0 1 2 3 4 5 6 7; do tap_text "$D"; done
  sleep 2
  adb exec-out screencap -p > shots/12-dialer-typed.png
  TYPED=$(adb shell rm -f /sdcard/u2.xml >/dev/null 2>&1; adb shell uiautomator dump /sdcard/u2.xml >/dev/null 2>&1; adb shell cat /sdcard/u2.xml 2>/dev/null | grep -o '07701234567' | head -1)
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
echo "--- 13-scan-settled (بعد 10 ثوانٍ)"
adb shell am start -n "$PKG/$CLSPKG.ScanActivity" >/dev/null 2>&1
sleep 10
adb exec-out screencap -p > shots/13-scan-settled.png


# ============ مكالمة وهمية كاملة: رنين ← رد ← إنهاء ← نافذة ما بعد المكالمة ============
echo "===== SIMULATED CALL ====="
adb shell input keyevent 3 >/dev/null 2>&1
adb shell cmd role add-role-holder android.app.role.DIALER $PKG >/dev/null 2>&1
echo "    telecom set-default-dialer: $(adb shell telecom set-default-dialer $PKG 2>&1 | head -1)"
sleep 4
HOLDER=$(adb shell telecom get-default-dialer 2>/dev/null)
echo "تطبيق الهاتف الافتراضي: $HOLDER"
case "$HOLDER" in
  *"$PKG"*)
    adb logcat -c
    adb emu gsm call 07700155711 >/dev/null 2>&1
    sleep 8
    adb exec-out screencap -p > shots/22-incoming.png

    # 1) هل ربط النظام خدمة المكالمات مال التطبيق؟
    if adb shell dumpsys telecom 2>/dev/null | grep -aq "Default-Dialer: BindingConnection \[connected, bound, \[ComponentInfo{$PKG"; then
      echo "خدمة المكالمات مربوطة بالنظام"
    else
      echo "::error::خدمة المكالمات لم تُربط رغم أن التطبيق هو الهاتف الافتراضي"
      FAIL=1
    fi

    # 2) هل استلم التطبيق المكالمة وأظهر إشعار الرنين؟
    if adb shell dumpsys notification --noredact 2>/dev/null | grep -aq "pkg=$PKG.*category=call"; then
      echo "إشعار المكالمة الواردة ظهر"
    else
      echo "::error::التطبيق لم يُظهر إشعار المكالمة الواردة"
      FAIL=1
    fi

    # 3) نرد على المكالمة ثم ننهيها، مثل مكالمة حقيقية
    adb emu gsm accept 07700155711 >/dev/null 2>&1
    sleep 5
    adb exec-out screencap -p > shots/23-active.png
    adb emu gsm cancel 07700155711 >/dev/null 2>&1
    sleep 10
    adb exec-out screencap -p > shots/24-postcall.png

    # 4) هل ظهرت نافذة ما بعد المكالمة بالرقم؟
    TOPD=$(adb shell dumpsys activity activities 2>/dev/null | grep -m1 topResumedActivity || true)
    echo "    بعد الإنهاء: $TOPD"
    adb shell rm -f /sdcard/c.xml >/dev/null 2>&1; adb shell uiautomator dump /sdcard/c.xml >/dev/null 2>&1
    P=$(adb shell cat /sdcard/c.xml 2>/dev/null | grep -o "0770 015 5711\|07700155711" | head -1)
    if [ -n "$P" ]; then
      echo "نافذة ما بعد المكالمة ظهرت بالرقم: $P"
    elif echo "$TOPD" | grep -q CallDialogActivity; then
      echo "::warning::نافذة ما بعد المكالمة ظهرت لكن الرقم غير ظاهر بالنص"
    else
      echo "::warning::لم تظهر نافذة ما بعد المكالمة (قد يمنعها النظام من الخلفية على المحاكي)"
      adb logcat -d 2>/dev/null | grep -aiE "$PKG.*(background|BAL|abort)" | tail -4 | sed 's/^/    /'
    fi

    # ======== حظر حقيقي: محظور لا يرن، وغير محظور يرن بنفس الظروف ========
    echo "===== BLOCKED CALL ====="
    BLK=07700155712
    CTL=07700155713
    adb shell am force-stop $PKG >/dev/null 2>&1
    sleep 3
    # نكتب قائمة الحظر مباشرة بملف إعدادات التطبيق (المفتاح آخر ٩ خانات)
    cat > /tmp/blocked.xml <<'XML'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="700155712">07700155712|test|1700000000000</string>
</map>
XML
    APPUID=$(adb shell stat -c %u /data/data/$PKG 2>/dev/null | tr -d '\r\n')
    APPCTX=$(adb shell stat -c %C /data/data/$PKG/shared_prefs 2>/dev/null | tr -d '\r\n')
    adb push /tmp/blocked.xml /sdcard/blocked.xml >/dev/null 2>&1
    adb shell cp /sdcard/blocked.xml /data/data/$PKG/shared_prefs/blocked.xml >/dev/null 2>&1
    adb shell chown "$APPUID:$APPUID" /data/data/$PKG/shared_prefs/blocked.xml >/dev/null 2>&1
    adb shell chmod 660 /data/data/$PKG/shared_prefs/blocked.xml >/dev/null 2>&1
    [ -n "$APPCTX" ] && adb shell chcon "$APPCTX" /data/data/$PKG/shared_prefs/blocked.xml >/dev/null 2>&1
    echo "    قائمة الحظر المكتوبة: $(adb shell cat /data/data/$PKG/shared_prefs/blocked.xml 2>/dev/null | tr -d '\r\n' | tail -c 90)"

    ring_check() {
      adb shell dumpsys notification --noredact 2>/dev/null | grep -aq "pkg=$PKG.*category=call" && echo 1 || echo 0
    }

    # (أ) الرقم المحظور: يجب ألا يرن
    adb logcat -c >/dev/null 2>&1
    adb emu gsm call $BLK >/dev/null 2>&1
    sleep 10
    RANG_BLK=$(ring_check)
    adb exec-out screencap -p > shots/25-blocked-call.png
    adb emu gsm cancel $BLK >/dev/null 2>&1
    sleep 4

    # (ب) رقم تحكّم غير محظور بنفس اللحظة: يجب أن يرن
    adb emu gsm call $CTL >/dev/null 2>&1
    sleep 10
    RANG_CTL=$(ring_check)
    adb emu gsm cancel $CTL >/dev/null 2>&1
    sleep 4
    echo "    محظور رنّ؟ $RANG_BLK   غير محظور رنّ؟ $RANG_CTL"

    if [ "$RANG_CTL" != "1" ]; then
      echo "::warning::رقم التحكّم لم يرن، فنتيجة الحظر غير حاسمة على هذا المحاكي"
      adb shell dumpsys telecom 2>/dev/null | grep -aiE "screening|disallow|blocked" | tail -4 | sed 's/^/    /'
    elif [ "$RANG_BLK" = "1" ]; then
      echo "::error::الرقم المحظور رنّ رغم أنه بقائمة الحظر"
      adb shell dumpsys telecom 2>/dev/null | grep -aiE "screening|disallow|blocked" | tail -6 | sed 's/^/    /'
      FAIL=1
    else
      echo "الحظر يشتغل فعلاً: المحظور لم يرن وغير المحظور رنّ"
    fi ;;
  *) echo "::warning::تعذّر جعل التطبيق هاتفاً افتراضياً؛ تخطّي اختبار المكالمة" ;;
esac

# ============ الديون ============
# كان كل دين ينحسب «أقرضت» مهما اختار المستخدم. نسجّل النوعين ونقرأ المحفوظ.
echo "===== DEBTS ====="
add_debt () { # اسم  مبلغ  [نص الخيار]
  adb shell am force-stop $PKG >/dev/null 2>&1; sleep 1
  adb shell am start -n "$PKG/$CLSPKG.BudgetActivity" >/dev/null 2>&1; sleep 4
  adb shell input keyevent 4; sleep 1   # نافذة الراتب
  adb shell am start -n "$PKG/$CLSPKG.BudgetActivity" >/dev/null 2>&1; sleep 2
  for _ in 1 2 3 4 5; do
    if tap_contains "دين جديد"; then break; fi
    adb shell input swipe 540 1700 540 900 300; sleep 1
  done
  [ -n "${3:-}" ] && tap_text "$3"
  tap_text "اسم الشخص"; adb shell input text "$1"; sleep 1
  tap_text "المبلغ"; adb shell input text "$2"; sleep 1
  adb exec-out screencap -p > "shots/35-debt-$1.png"
  tap_text "حفظ"; sleep 2
}
add_debt Ali 5000
add_debt Omar 7000 "داينت شخص (أعطيته فلوس)"
DEBTS=$(adb shell cat /data/data/$PKG/shared_prefs/budget.xml 2>/dev/null | sed 's/&quot;/"/g' | grep 'name="debts"')
echo "    $DEBTS"
if echo "$DEBTS" | python3 -c '
import sys,re,json
l=json.loads(re.search(r"(\[.*\])",sys.stdin.read()).group(1)); print("   ",l)
def pick(n): return next(d for d in l if n in d.values())
def owe(d): return next(v for k,v in d.items() if isinstance(v,bool))
assert owe(pick("Ali")) is True and owe(pick("Omar")) is False'; then
  echo "    نجح: نوعي الدين ينحفظون صح"
else echo "::error::نوع الدين ينحفظ غلط"; FAIL=1; fi
adb exec-out screencap -p > shots/36-debts.png

# ============ التذكيرات ============
# نكتب «آخر تبديل قبل 40 يوم» مباشرة بملف التطبيق ونطلق فحص التذكير نفسه
echo "===== REMINDERS ====="
r_has () { adb shell rm -f /sdcard/s.xml >/dev/null 2>&1; adb shell uiautomator dump /sdcard/s.xml >/dev/null 2>&1; adb shell cat /sdcard/s.xml 2>/dev/null | grep -qF "$1"; }
r_must () { if r_has "$2"; then echo "    نجح: $1"; else echo "::error::تذكيرات: $1 — ما لكيت «$2»"; FAIL=1; fi; }
r_note () { adb shell dumpsys notification --noredact 2>/dev/null | grep -aqF "$1"; }
# الدين: زر التذكير للي داينته فقط
adb shell am force-stop $PKG; sleep 1
adb shell am start -n "$PKG/$CLSPKG.BudgetActivity" >/dev/null 2>&1; sleep 3
adb shell input keyevent 4; sleep 1
adb shell am start -n "$PKG/$CLSPKG.BudgetActivity" >/dev/null 2>&1; sleep 3
for _ in 1 2 3 4 5; do r_has "Omar" && break; adb shell input swipe 540 1700 540 1100 300; sleep 1; done
tap_contains "Omar"
r_must "زر تذكير الشخص" "ذكّره بالواتساب"
adb exec-out screencap -p > shots/50-debt-menu.png
tap_contains "ذكّره بالواتساب"
r_must "الرسالة بيها المبلغ" "7,000"
adb exec-out screencap -p > shots/51-debt-remind.png
adb shell input keyevent 4; sleep 1; r_has "الرسالة" && adb shell input keyevent 4; sleep 1
tap_contains "Ali"
if r_has "ذكّره بالواتساب"; then echo "::error::زر التذكير طالع للي أنا مداين منه"; FAIL=1; else echo "    نجح: ما يطلع للي أنا مداين منه"; fi
adb shell input keyevent 4; sleep 1
# الدهن والنسخة
adb shell am force-stop $PKG; sleep 1
OLD=$(( ($(adb shell date +%s | tr -d '\r') - 40*86400) ))000
cat > /tmp/remind.xml <<XML
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <boolean name="oil_on" value="true" />
    <int name="oil_days" value="30" />
    <long name="oil_last" value="$OLD" />
    <long name="bk_first" value="$OLD" />
</map>
XML
RU=$(adb shell stat -c %u /data/data/$PKG | tr -d '\r\n'); RC=$(adb shell stat -c %C /data/data/$PKG/shared_prefs | tr -d '\r\n')
adb push /tmp/remind.xml /sdcard/remind.xml >/dev/null 2>&1
RF=/data/data/$PKG/shared_prefs/remind.xml
adb shell "cp /sdcard/remind.xml $RF; chown $RU:$RU $RF; chmod 660 $RF; chcon $RC $RF"
adb shell am start -n "$PKG/$CLSPKG.RemindActivity" >/dev/null 2>&1; sleep 4
r_must "حساب التأخير" "تأخر 10 أيام"
adb exec-out screencap -p > shots/52-remind.png
adb shell input keyevent 3; sleep 1
adb shell am broadcast -a com.aftercall.app.REMIND -n "$PKG/$CLSPKG.RemindReceiver" >/dev/null 2>&1; sleep 3
if r_note "وقت تبديل الدهن"; then echo "    نجح: إشعار الدهن"; else echo "::error::إشعار الدهن ما طلع"; FAIL=1; fi
if r_note "احفظ نسخة من بياناتك"; then echo "    نجح: إشعار النسخة"; else echo "::error::إشعار النسخة ما طلع"; FAIL=1; fi
adb shell cmd statusbar expand-notifications; sleep 2
adb exec-out screencap -p > shots/53-remind-notifs.png
adb shell cmd statusbar collapse; sleep 1
if adb shell dumpsys alarm 2>/dev/null | grep -aq "com.aftercall.app.REMIND"; then echo "    نجح: المنبّه اليومي مسجّل"; else echo "::error::المنبّه اليومي ما انسجل"; FAIL=1; fi
adb shell am broadcast -a com.aftercall.app.OIL_DONE -n "$PKG/$CLSPKG.RemindReceiver" >/dev/null 2>&1; sleep 2
if r_note "وقت تبديل الدهن"; then echo "::error::الإشعار بقى بعد «بدّلته اليوم»"; FAIL=1; else echo "    نجح: «بدّلته اليوم» يسكّته"; fi
adb shell am start -n "$PKG/$CLSPKG.RemindActivity" >/dev/null 2>&1; sleep 3
r_must "العد بدأ من جديد" "باقي 30 يوم"
adb exec-out screencap -p > shots/54-remind-ok.png
tap_contains "كل كم يوم؟"; sleep 1
adb exec-out screencap -p > shots/55-remind-days.png
adb shell input keyevent 4; sleep 1; adb shell input keyevent 4; sleep 1
adb shell am start -n "$PKG/$CLSPKG.SettingsActivity" --ez save_backup true >/dev/null 2>&1; sleep 5
adb exec-out screencap -p > shots/56-backup-save.png
TOPB=$(adb shell dumpsys activity activities | grep -m1 topResumedActivity)
case "$TOPB" in *documentsui*) echo "    نجح: فتح حفظ الملف مباشرة" ;; *) echo "::error::ما فتح حفظ الملف: $TOPB"; FAIL=1 ;; esac
adb shell input keyevent 4; sleep 1; adb shell input keyevent 3; sleep 1
# مكالمتين فائتتين من رقمين: لازم يبقن ثنينهن
if adb shell telecom get-default-dialer 2>/dev/null | grep -q "$PKG"; then
  for M in 07700155721 07700155722; do
    adb emu gsm call $M >/dev/null 2>&1; sleep 7; adb emu gsm cancel $M >/dev/null 2>&1; sleep 5
  done
  adb shell input keyevent 3
  if r_note 07700155721 && r_note 07700155722; then echo "    نجح: كل مكالمة فائتة إلها إشعارها"; else echo "::error::إشعار مكالمة فائتة انمسح"; FAIL=1; fi
fi
adb shell am force-stop $PKG; sleep 1

# ============ شريحتين ============
# المحاكي بيه شريحة وحدة، فنسجّل حساب شريحة ثانية عند النظام نفسه ونفحص
# الواجهات بالطريق الحقيقي. قبلها نتأكد أن صاحب الشريحة الوحدة ما تغيّر عليه شي.
echo "===== DUAL SIM ====="
ui_has () { # يدوّر نص بالشاشة الحالية
  adb shell rm -f /sdcard/s.xml >/dev/null 2>&1; adb shell uiautomator dump /sdcard/s.xml >/dev/null 2>&1
  adb shell cat /sdcard/s.xml 2>/dev/null | grep -qF "$1"
}
must () { # وصف  نص
  if ui_has "$2"; then echo "    نجح: $1"; else echo "::error::شريحتين: $1 — ما لكيت «$2»"; FAIL=1; fi
}
SIMCOMP=com.android.phone/com.android.services.telephony.TelephonyConnectionService
adb shell am force-stop $PKG >/dev/null 2>&1; sleep 2
adb shell am start -n "$PKG/$CLSPKG.DialerActivity" >/dev/null 2>&1; sleep 4; dismiss_dialogs
if ui_has "شريحة"; then echo "::error::جهاز بشريحة وحدة ظهرت له أزرار الشرايح"; FAIL=1; else echo "    نجح: شريحة وحدة = الشكل العادي"; fi
SIM1=$(adb shell content query --uri content://call_log/calls --projection subscription_id 2>/dev/null | grep -o 'subscription_id=.*' | grep -v NULL | head -1 | cut -d= -f2 | tr -d '\r')
echo "    معرّف الشريحة الأصلية: $SIM1"
adb shell telecom register-sim-phone-account $SIMCOMP TESTSIM2 0 Zain tel:07800000000 2>&1 | grep -aE "Success|Error"
adb shell telecom set-phone-account-enabled $SIMCOMP TESTSIM2 0 2>&1 | head -2
NOW=$(adb shell date +%s | tr -d '\r')
addlog () { adb shell content insert --uri content://call_log/calls --bind number:s:$1 --bind type:i:$2 --bind "date:l:$((NOW-$3))000" --bind duration:i:35 --bind new:i:0 --bind subscription_id:s:"$4" --bind subscription_component_name:s:$SIMCOMP; }
addlog 07701110001 1 60 TESTSIM2; addlog 07701110002 2 120 "$SIM1"; addlog 07701110003 3 180 TESTSIM2
sleep 2
adb shell am start -n "$PKG/$CLSPKG.DialerActivity" >/dev/null 2>&1; sleep 4; dismiss_dialogs
if ! ui_has "شريحة 2"; then
  adb shell dumpsys telecom 2>/dev/null | grep -aiE "TESTSIM2|PhoneAccount:" | head -6
fi
must "زر الشريحة 1 باللوحة" "شريحة 1"
must "زر الشريحة 2 باللوحة" "شريحة 2"
adb exec-out screencap -p > shots/40-dual-dialer.png
adb shell am start -n "$PKG/$CLSPKG.LogActivity" >/dev/null 2>&1; sleep 4
must "تصفية السجل" "الكل"
adb exec-out screencap -p > shots/41-dual-log.png
tap_contains 'text="شريحة 2' ; sleep 1
must "مكالمة الشريحة 2 بالتصفية" "0770 111 0001"
if ui_has "0770 111 0002"; then echo "::error::تصفية الشريحة 2 تعرض مكالمة الشريحة 1"; FAIL=1; fi
adb exec-out screencap -p > shots/42-dual-log-filter.png
adb shell am start -n "$PKG/$CLSPKG.CallDialogActivity" --es number 07701110001 --es name Test --es sim TESTSIM2 >/dev/null 2>&1; sleep 3
must "نافذة ما بعد المكالمة تعرف الشريحة" "اتصال من شريحة 2"
adb exec-out screencap -p > shots/43-dual-postcall.png
adb shell input keyevent 4; sleep 1
adb shell am start -n "$PKG/$CLSPKG.CallDialogActivity" --es number 07701110009 >/dev/null 2>&1; sleep 3
tap_text "اتصال"; sleep 1
must "يسأل لما الشريحة مو معروفة" "تتصل من أي شريحة؟"
adb exec-out screencap -p > shots/44-dual-ask.png
adb shell input keyevent 4; sleep 1; adb shell input keyevent 4; sleep 1
if adb shell telecom get-default-dialer 2>/dev/null | grep -q "$PKG"; then
  # مكالمة واردة حقيقية على الشريحة الأصلية
  adb emu gsm call 07700155714 >/dev/null 2>&1; sleep 6
  adb shell am start -n "$PKG/$CLSPKG.InCallActivity" >/dev/null 2>&1; sleep 3
  adb exec-out screencap -p > shots/45-dual-incoming.png
  must "المكالمة الواردة تبين شريحتها" "على شريحة"
  adb emu gsm accept 07700155714 >/dev/null 2>&1; sleep 3
  adb emu gsm cancel 07700155714 >/dev/null 2>&1; sleep 6
  adb exec-out screencap -p > shots/46-dual-after.png
  if ui_has "اتصال من شريحة"; then echo "    نجح: بعد المكالمة يرجع بنفس الشريحة"; else echo "::warning::نافذة ما بعد المكالمة ما ظهرت أو بدون شريحة"; fi
  adb shell input keyevent 4; sleep 1
  # صادرة: ضغطة الشريحة تفتح النافذة وزرها يتصل، والضغط المطوّل يتصل مباشرة.
  # كل محاولة برقم مختلف حتى ما تنجح بسبب سجل المحاولة اللي قبلها
  for CASE in "1 tap 1" "2 tap 2" "2 long 3"; do
    read -r N HOW LAST <<< "$CASE"
    adb shell am force-stop $PKG >/dev/null 2>&1; sleep 2
    adb shell am start -n "$PKG/$CLSPKG.DialerActivity" >/dev/null 2>&1; sleep 4
    for D in 0 7 7 0 1 $LAST; do tap_text "$D" >/dev/null; done
    if [ $HOW = tap ]; then
      tap_contains "text=\"شريحة $N"; sleep 2
      must "ضغطة الشريحة $N تفتح النافذة" "اتصال من شريحة $N"
      adb exec-out screencap -p > shots/47-dual-window-$N.png
      tap_text "اتصال من شريحة $N"; sleep 3
    else
      adb shell rm -f /sdcard/lp.xml >/dev/null 2>&1; adb shell uiautomator dump /sdcard/lp.xml >/dev/null 2>&1
      B=$(adb shell cat /sdcard/lp.xml 2>/dev/null | tr '>' '\n' | grep -F "text=\"شريحة $N" | grep -o 'bounds="[^"]*"' | head -1 | grep -o '[0-9]\+')
      X=$(( ($(echo "$B"|sed -n 1p)+$(echo "$B"|sed -n 3p))/2 )); Y=$(( ($(echo "$B"|sed -n 2p)+$(echo "$B"|sed -n 4p))/2 ))
      adb shell input swipe $X $Y $X $Y 900; sleep 3
    fi
    adb exec-out screencap -p > shots/48-dual-out-$N-$HOW.png
    WANT="$SIM1"; [ $N = 2 ] && WANT=TESTSIM2
    adb shell input keyevent 6 >/dev/null 2>&1; sleep 4
    adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard >/dev/null 2>&1
    adb shell content query --uri content://call_log/calls --projection number:subscription_id --sort "date\ DESC" 2>/dev/null | head -1 | tee /tmp/last.txt | sed 's/^/      آخر سجل: /'
    if grep -q "number=07701$LAST," /tmp/last.txt && grep -q "subscription_id=$WANT" /tmp/last.txt; then
      echo "    نجح: شريحة $N ($HOW) طلعت من الشريحة الصح"
    else
      echo "::error::صادرة شريحة $N ($HOW) ما طلعت أو طلعت من حساب ثاني"; FAIL=1
    fi
  done
  # كود رصيد: ينطلب مباشرة بدون نافذة الخيارات
  adb shell am force-stop $PKG >/dev/null 2>&1; sleep 2
  adb shell am start -n "$PKG/$CLSPKG.DialerActivity" >/dev/null 2>&1; sleep 4
  for D in "*" 1 3 3 "#"; do tap_text "$D" >/dev/null; done
  tap_contains 'text="شريحة 1'; sleep 3
  adb exec-out screencap -p > shots/49-dual-ussd.png
  if ui_has "اتصال واتساب"; then echo "::error::كود الرصيد فتح نافذة الخيارات"; FAIL=1; else echo "    نجح: كود الرصيد انطلب مباشرة"; fi
  adb shell input keyevent 4; sleep 1; adb shell input keyevent 6 >/dev/null 2>&1; sleep 2
fi
adb shell telecom unregister-phone-account $SIMCOMP TESTSIM2 0 >/dev/null 2>&1
adb shell input keyevent 6 >/dev/null 2>&1; adb shell telecom cleanup-stuck-calls >/dev/null 2>&1
# زر إنهاء المكالمة يطفي الشاشة إذا ماكو مكالمة
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard >/dev/null 2>&1
adb shell input keyevent 3; sleep 3

# ============ الوضع الداكن ============
echo "===== DARK MODE ====="
adb shell am force-stop $PKG >/dev/null 2>&1
# نضبط الإعداد مباشرة على «داكن دائماً» لنصوّر بلا انتظار الغروب
adb shell "run-as $PKG cat /data/data/$PKG/shared_prefs/settings.xml" >/dev/null 2>&1
adb shell am start -n "$PKG/$CLSPKG.SettingsActivity" >/dev/null 2>&1
sleep 4
dismiss_dialogs
# شاشة الإعدادات طويلة والزر تحت الطيّة، فننزل حتى يظهر
FOUNDDARK=0
for SCROLL in 1 2 3 4 5; do
  if tap_contains "الوضع الداكن"; then FOUNDDARK=1; break; fi
  adb shell input swipe 540 1700 540 700 300
  sleep 2
done
if [ "$FOUNDDARK" = "1" ]; then
  sleep 2
  tap_contains "داكن دائماً"
  sleep 4
  adb exec-out screencap -p > shots/30-dark-settings.png
  for S in MainActivity DialerActivity LogActivity BudgetActivity BlockedActivity RemindActivity; do
    dismiss_dialogs
    adb shell am start -n "$PKG/$CLSPKG.$S" >/dev/null 2>&1
    sleep 4
    adb exec-out screencap -p > "shots/31-dark-$S.png"
  done
  # نافذة منبثقة داكنة: كانت تبقى بيضاء ونصّها فاتح فلا يُقرأ
  adb shell am start -n "$PKG/$CLSPKG.BlockedActivity" >/dev/null 2>&1
  sleep 3
  if tap_contains "إضافة رقم"; then
    sleep 3
    adb exec-out screencap -p > shots/32-dark-dialog.png
    echo "لقطة نافذة داكنة جاهزة"
  else
    echo "::warning::ما فتحت نافذة الإضافة للقطة الداكنة"
  fi
  adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1
  echo "لقطات الوضع الداكن جاهزة"
else
  echo "::warning::لم أجد زر الوضع الداكن في الإعدادات"
fi

# خطأ النوافذ البيضاء في الوضع الداكن اكتُشف بالعين لا بالاختبار. هذا
# الفحص يقيس نسبة البكسلات شبه البيضاء: الشاشات السليمة صفر بالمئة،
# والمعطوبة كانت ١٣ إلى ١٤ بالمئة. الحد ٦ بالمئة.
echo "===== DARK MODE BRIGHTNESS ====="
if ls shots/3*-dark-*.png >/dev/null 2>&1; then
  pip install --quiet --disable-pip-version-check pillow --break-system-packages >/dev/null 2>&1 \
    || pip install --quiet --disable-pip-version-check pillow >/dev/null 2>&1
  DARKOUT=$(python3 - <<'PYEOF'
import glob, sys, warnings
warnings.filterwarnings("ignore")
try:
    from PIL import Image
except Exception as e:
    print("SKIP لم تتوفر مكتبة الصور: %s" % e)
    sys.exit(0)
LIMIT = 6
bad = []
for f in sorted(glob.glob("shots/3*-dark-*.png")):
    try:
        im = Image.open(f).convert("L").resize((180, 380))
    except Exception as e:
        print("SKIP %s: %s" % (f, e))
        continue
    px = list(im.getdata())
    pct = sum(1 for p in px if p >= 200) * 100 // len(px)
    print("    %-34s %d%%" % (f.split("/")[-1], pct))
    if pct > LIMIT:
        bad.append((f, pct))
for f, pct in bad:
    print("BAD %s %d" % (f, pct))
PYEOF
)
  echo "$DARKOUT" | grep -av "^BAD \|^SKIP " || true
  echo "$DARKOUT" | grep -a "^SKIP " | sed 's/^SKIP /::warning::/' || true
  if echo "$DARKOUT" | grep -aq "^BAD "; then
    echo "$DARKOUT" | grep -a "^BAD " | while read -r _ F P; do
      echo "::error::$F فيه $P بالمئة مساحة بيضاء بالوضع الداكن — غالباً نافذة أو حقل ما تبع المظهر"
    done
    FAIL=1
  else
    echo "كل شاشات الوضع الداكن معتمة فعلاً"
  fi
else
  echo "::warning::ما كو لقطات داكنة لفحصها"
fi

# الساعة والبطارية وأزرار الرجوع: كانت بيضاء على خلفية فاتحة فاختفت،
# واكتشفها مستخدم. نقيس فرق السطوع بين الأيقونات وخلفية الشريط.
echo "===== BAR ICONS ====="
python3 -c "import PIL" 2>/dev/null || pip install --quiet pillow --break-system-packages >/dev/null 2>&1 || pip install --quiet pillow >/dev/null 2>&1
BAROUT=$(python3 - <<'PYEOF'
import glob, sys
try:
    from PIL import Image
except Exception:
    print("SKIP"); sys.exit(0)
fs = [f for p in ("0[1-6]*", "09*", "12*", "30*", "31*", "40*", "41*") for f in sorted(glob.glob("shots/%s.png" % p))]
for f in fs:
    if "budget" in f.lower(): continue   # تفتح فوقها نافذة تعتّم الشريط
    im = Image.open(f).convert("L"); w, h = im.size
    for part, box in (("status", (0, 20, w, 110)), ("nav", (w * 3 // 10, h - 50, w * 7 // 10, h - 10))):
        c = im.crop(box); bg = max(c.getcolors(256))[1]; lo, hi = c.getextrema()
        d = max(bg - lo, hi - bg)
        print("%s %s %s bg=%d diff=%d" % ("OK" if d >= 80 else "BAD", f.split("/")[-1], part, bg, d))
PYEOF
)
echo "$BAROUT" | sed 's/^/    /'
if echo "$BAROUT" | grep -q "^BAD"; then echo "::error::أيقونات الشريط ما تبين على خلفيتها"; FAIL=1; fi

echo "===== أي تطبيق تعلّق؟ ====="
adb logcat -d 2>/dev/null | grep -a "ANR in" | sed 's/.*ANR in /ANR: /' | sort -u | head -5 || echo "لا شيء"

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
