# Legacy Cloud Functions (not deployed)

The app now runs on Firebase's free **Spark** plan: everything these functions did is done by the
app itself (`app/src/main/java/com/jeeb/app/data/remote/ServerlessBackend.kt` and the outbox
processor), and `../firestore.rules` validates every write. This folder is kept for reference only;
deploying it would require the Blaze plan and would double-write the activity log.
