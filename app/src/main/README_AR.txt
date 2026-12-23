أيقونة تطبيق مساعد البائع

انسخ مجلدات res/mipmap-* إلى app/src/main/res/ في مشروع Android.
يجب أن يكون المسار النهائي مثلاً: app/src/main/res/mipmap-mdpi/ic_launcher.png

ثم أضف داخل وسم <application> في AndroidManifest.xml:
android:icon="@mipmap/ic_launcher"
android:roundIcon="@mipmap/ic_launcher_round"

لا تستبدل ملف AndroidManifest.xml بالكامل؛ أضف الخاصيتين فقط إلى وسم application الحالي.
