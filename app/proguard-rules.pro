# حولني — قواعد R8
#
# القاعدة الأهم: كل كود التطبيق يبقى كما هو، بلا تغيير أسماء ولا حذف ولا
# إعادة ترتيب. التصغير يطبَّق على المكتبات الخارجية فقط، حتى تبقى شاشة
# ما بعد المكالمة وماسح الأرقام تعمل بنفس سلوكها بالضبط.
-keep class com.aftercall.app.** { *; }
-keepclassmembers class com.aftercall.app.** { *; }

# ML Kit: قارئ النص على الجهاز. المكتبة تحمل قواعدها الخاصة، وهذه إضافة
# احترازية لواجهات التعرف على النص التي تُستدعى عبر الانعكاس.
-keep class com.google.mlkit.vision.text.** { *; }
-keep class com.google.mlkit.common.** { *; }
-keep @interface com.google.android.gms.common.annotation.KeepName
-keepnames @com.google.android.gms.common.annotation.KeepName class *
-dontwarn com.google.**

# libphonenumber: يقرأ بيانات الدول من assets بأسماء أصناف نصية.
-keep class io.michaelrocks.libphonenumber.android.** { *; }
-dontwarn io.michaelrocks.**

# CameraX
-dontwarn androidx.camera.**

# أسماء الملفات وأرقام الأسطر تبقى حتى تكون تقارير الأعطال مفهومة.
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod
-renamesourcefileattribute SourceFile

-allowaccessmodification
