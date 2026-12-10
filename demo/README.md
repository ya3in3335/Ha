# Demo APK — وضع العرض

`jeeb-demo.apk` is built **without** `google-services.json`, so the app runs in **demo mode**:

- Sign in with «دخول تجريبي» (no Google account, no internet), then choose a username.
- A sample shop («محل المواد الغذائية») with branches, lists and items is loaded. It is **demo data**,
  labelled as such on every screen, kept in memory on the phone and erased when the app closes.
- Every feature works locally: lists, items, partial receipt with automatic remaining quantity,
  branches, team roles and permissions, invitations, activity log, notifications, search, dark mode.
- Nothing is sent anywhere and nothing is shared with other people. Real-time sharing needs Firebase.

Built from the debug variant (the exact build covered by `DemoFlowTest`).

To get the real, shared app: follow [../docs/FIREBASE_SETUP.md](../docs/FIREBASE_SETUP.md).
A real build is signed with a different key, so uninstall this demo before installing it.


## التحديث الإجباري

عند كل فتح للتطبيق يقرأ الملف `demo/update.json` من GitHub. إذا كان `versionCode` فيه أكبر من الإصدار المثبّت تظهر بطاقة تحديث تغطي التطبيق كاملًا ولا يمكن إغلاقها حتى يُثبَّت الإصدار الجديد (يُحمَّل داخل التطبيق ثم يفتح مثبّت أندرويد). آخر نسخة من الملف تُحفظ، فتبقى البطاقة حتى بدون إنترنت.

لنشر تحديث جديد:

```bash
scripts/release-demo.sh 1.2.0 "ميزة جديدة" "إصلاح مشكلة"
git add demo app/build.gradle.kts && git commit -m "Release 1.2.0" && git push
```

كل الإصدارات موقّعة بنفس المفتاح `app/debug.keystore` (مفتاح تجريبي فقط) حتى يُثبَّت التحديث فوق النسخة القديمة.
