# Firestore model mapping uses Map<String, Any?> manually — no reflection-based POJOs needed.
-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod
# kotlinx.serialization (type-safe navigation routes)
-keepclassmembers class com.jeeb.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.jeeb.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep @kotlinx.serialization.Serializable class com.jeeb.app.** { *; }
# Credential Manager / Google ID
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }
