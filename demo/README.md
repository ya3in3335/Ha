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
