plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

/** From GitHub's secrets, never from a file in the repository. Without them the build still works, unsigned. */
fun secret(name: String) = System.getenv(name).orEmpty()

android {
    namespace = "app.nearlythere"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "app.nearlythere"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "1.1.1"
        buildConfigField("String", "FIREBASE_API_KEY", "\"${secret("FIREBASE_API_KEY").ifEmpty { "missing" }}\"")
        buildConfigField("String", "GOOGLE_WEB_CLIENT", "\"${secret("GOOGLE_WEB_CLIENT").ifEmpty { "missing" }}\"")
        // Two kinds of phones, and the emulator that GitHub tests on.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }
    androidResources { localeFilters += listOf("en", "ta"); noCompress += "ntr" }
    signingConfigs {
        if (secret("KEYSTORE_FILE").isNotEmpty()) create("release") {
            storeFile = file(secret("KEYSTORE_FILE")); storePassword = secret("KEYSTORE_PASSWORD")
            keyAlias = "nearlythere"; keyPassword = secret("KEYSTORE_PASSWORD")
        }
    }
    buildTypes {
        debug { buildConfigField("boolean", "TRIAL", "false") }
        release {
            isMinifyEnabled = true; isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
            buildConfigField("boolean", "TRIAL", "false")
        }
        // The same app, but talking to a stand-in database on GitHub's own computer, where a test may turn back the time. Never published.
        create("trial") {
            initWith(getByName("release"))
            buildConfigField("boolean", "TRIAL", "true")
            matchingFallbacks += "release"
        }
    }
    // The map library is packed tightly: a much smaller download for a little more space on the phone.
    packaging { jniLibs { useLegacyPackaging = true } }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    lint { textReport = true; warningsAsErrors = false; abortOnError = true; checkReleaseBuilds = false; error += listOf("MissingTranslation", "ExtraTranslation", "HardcodedText", "ContentDescription") }
}

dependencies {
    implementation(project(":engine"))
    implementation(project(":look"))
    implementation(platform("androidx.compose:compose-bom:2026.01.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation(platform("com.google.firebase:firebase-bom:35.3.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-database")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.11.0")
    implementation("androidx.credentials:credentials:1.6.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.6.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.2.1")
    // The line to the watch. It runs over Bluetooth and costs nothing.
    implementation("com.google.android.gms:play-services-wearable:20.0.1")
    // Google's way to open an app on the watch from the phone.
    implementation("androidx.wear:wear-remote-interactions:1.2.0")
    // The plain "android-sdk" draws only with Vulkan and crashes on phones without it.
    implementation("org.maplibre.gl:android-sdk-opengl:13.8.1")
}
