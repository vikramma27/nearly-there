// The app for the watch. It has the same name and signature as the phone's app. Only so do the two hear each other.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

fun secret(name: String) = System.getenv(name).orEmpty()

android {
    namespace = "app.nearlythere.watch"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "app.nearlythere"
        // Wear OS 3, which is every Galaxy Watch since the Watch 4.
        minSdk = 30
        targetSdk = 36
        versionCode = 3
        versionName = "1.1.1"
    }
    androidResources { localeFilters += listOf("en", "ta") }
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
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
            buildConfigField("boolean", "TRIAL", "false")
        }
        // For tests on GitHub, where a watch cannot be paired with a phone: the line runs over a cable instead of Bluetooth. Never published.
        create("trial") { initWith(getByName("release")); buildConfigField("boolean", "TRIAL", "true"); matchingFallbacks += "release" }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    lint { textReport = true; abortOnError = true; checkReleaseBuilds = false; error += listOf("MissingTranslation", "ExtraTranslation", "HardcodedText", "ContentDescription") }
}

dependencies {
    implementation(project(":engine"))
    implementation(project(":look"))
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.wear.compose:compose-foundation:1.6.2")
    implementation("androidx.wear:wear:1.4.0")
    implementation("androidx.wear:wear-ongoing:1.1.1")
    implementation("com.google.android.gms:play-services-wearable:20.0.1")
    // The line above brings a version that is too old to ask for permissions reliably.
    constraints { implementation("androidx.fragment:fragment:1.8.9") }
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.11.0")
}
