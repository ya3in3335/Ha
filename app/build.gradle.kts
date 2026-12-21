import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// google-services.json is NOT committed (it identifies your own Firebase project).
// If it is missing the app still builds, but shows a "Firebase not configured" screen.
val hasGoogleServices = file("google-services.json").exists()
if (hasGoogleServices) {
    apply(plugin = libs.plugins.google.services.get().pluginId)
} else {
    logger.warn("⚠️  app/google-services.json not found — building without Firebase config. See docs/FIREBASE_SETUP.md")
}

val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.jeeb.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.jeeb.app"
        minSdk = 26
        targetSdk = 35
        // Releases built by scripts/cloudshell-release.sh pass these; the defaults are for local builds.
        versionCode = (project.findProperty("jeeb.versionCode") as String?)?.toInt() ?: 2
        versionName = (project.findProperty("jeeb.versionName") as String?) ?: "1.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }
        // The 3D map ships native code: phones are ARM; debug builds add x86_64 for the emulator.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }

        buildConfigField("boolean", "FIREBASE_CONFIGURED", hasGoogleServices.toString())
        // Host used to build invitation links (Firebase Hosting domain). Override in gradle.properties: jeeb.inviteHost=your-project.web.app
        val inviteHost = (project.findProperty("jeeb.inviteHost") as String?) ?: "jeeb-app.web.app"
        buildConfigField("String", "INVITE_HOST", "\"$inviteHost\"")
        manifestPlaceholders["inviteHost"] = inviteHost
        // Set to true to talk to the local Firebase Emulator Suite (10.0.2.2 from the Android emulator).
        val useEmulators = (project.findProperty("jeeb.useEmulators") as String?)?.toBoolean() ?: false
        buildConfigField("boolean", "USE_EMULATORS", useEmulators.toString())
        // Forced-update manifest (JSON with versionCode/versionName/apkUrl/notes). Empty string disables the check.
        val updateUrl = (project.findProperty("jeeb.updateManifestUrl") as String?)
            ?: "https://raw.githubusercontent.com/ya3in3335/Ha/ccr-418347a0-vzkh4k/demo/update.json"
        buildConfigField("String", "UPDATE_MANIFEST_URL", "\"$updateUrl\"")
        // Billing server (Cloudflare Worker that talks to Chargily). Empty string = payments off (plans still shown).
        val billingUrl = ((project.findProperty("jeeb.billingUrl") as String?) ?: "").trimEnd('/')
        buildConfigField("String", "BILLING_URL", "\"$billingUrl\"")
    }

    signingConfigs {
        // Fixed debug key committed to the repo, so every demo APK can install over the previous one
        // (an update signed with a different key is rejected by Android).
        getByName("debug") {
            storeFile = rootProject.file("app/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ""
            ndk { abiFilters += "x86_64" }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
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
    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
        unitTests.all { test ->
            // Optional: point Robolectric at a Maven mirror (e.g. -Probolectric.repoUrl=...) when Maven Central is unreachable.
            (project.findProperty("robolectric.repoUrl") as String?)?.let { test.systemProperty("robolectric.dependency.repo.url", it) }
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.hilt.work)
    ksp(libs.hilt.androidx.compiler)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.datastore)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.messaging)
    implementation(libs.firebase.appcheck.playintegrity)
    debugImplementation(libs.firebase.appcheck.debug)

    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play)
    implementation(libs.googleid)
    implementation(libs.coil.compose)
    // Delivery companies: MapLibre vector map (OpenFreeMap tiles, no API key, 3D) + the phone's current location.
    implementation(libs.maplibre)
    implementation(libs.play.services.location)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.work.testing)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    androidTestImplementation(libs.androidx.test.ext)
    androidTestImplementation(libs.androidx.espresso)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.truth)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
