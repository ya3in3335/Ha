// Owner (admin) app: a separate Android app, built by GitHub Actions (.github/workflows/admin-app.yml).
// admin/google-services.json is NOT committed: scripts/cloudshell-admin.sh creates it and stores it
// as the GitHub secret ADMIN_GOOGLE_SERVICES. Without it the app builds but shows a setup screen.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val hasGoogleServices = file("google-services.json").exists()
if (hasGoogleServices) apply(plugin = libs.plugins.google.services.get().pluginId)

android {
    namespace = "com.jeeb.admin"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.jeeb.admin"
        minSdk = 26
        targetSdk = 35
        versionCode = (project.findProperty("jeeb.adminVersionCode") as String?)?.toInt() ?: 1
        versionName = "1.0.${versionCode}"
        buildConfigField("boolean", "FIREBASE_CONFIGURED", hasGoogleServices.toString())
        // SHA-256 of the only Google account allowed in (lower-case email). The email itself is not stored
        // in this public repo. The real check is in firestore.rules (owners/{email}); this one just
        // refuses other accounts up front. Override: -Pjeeb.ownerEmailSha256=<hex>
        val ownerHash = (project.findProperty("jeeb.ownerEmailSha256") as String?)
            ?: "f0989256ac8856c379a1b5472b73ac0e21dafc32965ca8ea7a89a9443c0eeec9"
        buildConfigField("String", "OWNER_EMAIL_SHA256", "\"$ownerHash\"")
    }

    signingConfigs {
        // Same fixed key as the main app's demo builds, so each new admin APK installs over the previous one.
        // Its SHA-1 is registered for com.jeeb.admin in Firebase by scripts/cloudshell-admin.sh (Google sign-in).
        getByName("debug") {
            storeFile = rootProject.file("app/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.messaging)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play)
    implementation(libs.googleid)
    testImplementation(libs.junit)
}
