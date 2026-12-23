adb root; adb wait-for-device; sleep 20
C=com.android.phone/com.android.services.telephony.TelephonyConnectionService
echo "== usage"; adb shell telecom help 2>&1 | head -80
echo "== reg"; adb shell telecom register-sim-phone-account $C TESTSIM2 0 Zain tel:123 2>&1 | tail -5
adb shell telecom register-sim-phone-account -e $C TESTSIM2 0 Zain 2>&1 | tail -5
adb shell dumpsys telecom | grep -a "PhoneAccount:" | head
echo "== sims"; adb shell telecom get-max-phones; adb shell telecom get-sim-config; adb shell cmd phone help 2>&1 | grep -iE "sim|sub|slot" | head -30
adb shell getprop | grep -iE "multisim|sim.slots"
adb shell telecom set-sim-count 2; sleep 30
adb shell telecom get-sim-config; adb shell dumpsys telecom | grep -a "PhoneAccount:" | head
adb shell content query --uri content://telephony/siminfo --projection _id:sim_id:display_name:icc_id
