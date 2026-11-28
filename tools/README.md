# أدوات تدريب قارئ الأرقام العربية (digits.bin)
- gen.py: يولّد data.npz (بيانات صناعية من الخطوط) ← شغّله أولًا (يحتاج numpy, opencv, pillow)
- train2.py a,b w_ab.npz: يدرّب الشبكة (sklearn MLP) مع عينات حقيقية من real.pkl
- يحوّل الأوزان إلى digits.bin: انظر train.py (صيغة big-endian: in,hid,out ثم W1,b1,W2,b2)
- pipe.py / evalw.py: نسخة Python مطابقة لـ DigitCore.kt للاختبار
- core.py: استخراج الميزات (يجب أن يطابق feat في DigitCore.kt)
