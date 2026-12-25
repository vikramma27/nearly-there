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
        versionCode = 1
        versionName = "0.1.0"
    }
    androidResources { localeFilters += listOf("en", "ta") }
    signingConfigs {
        if (secret("KEYSTORE_FILE").isNotEmpty()) create("release") {
            storeFile = file(secret("KEYSTORE_FILE")); storePassword = secret("KEYSTORE_PASSWORD")
            keyAlias = "nearlythere"; keyPassword = secret("KEYSTORE_PASSWORD")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true; isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    lint { warningsAsErrors = false; abortOnError = true; checkReleaseBuilds = false; error += listOf("MissingTranslation", "ExtraTranslation", "HardcodedText", "ContentDescription") }
}

dependencies {
    implementation(project(":engine"))
    implementation(platform("androidx.compose:compose-bom:2026.01.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.core:core-ktx:1.17.0")
}
