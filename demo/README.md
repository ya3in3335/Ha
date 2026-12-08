# Demo APK

`jeeb-demo-no-firebase.apk`: a release (R8-minified) build signed with the **debug key**, built **without**
`google-services.json`. On launch it shows the "Firebase not configured" screen. It contains no fake data.

To get a fully working app, follow [../docs/FIREBASE_SETUP.md](../docs/FIREBASE_SETUP.md) and build your own:
`./gradlew assembleRelease`.
