// What phone and watch share for the eye: colours, letters, the icon and the turn signs.
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.nearlythere.look"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig { minSdk = 26 }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}

dependencies {
    api(project(":engine"))
    api(platform("androidx.compose:compose-bom:2026.01.01"))
    api("androidx.compose.ui:ui")
    api("androidx.compose.foundation:foundation")
}
