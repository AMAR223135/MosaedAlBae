plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.omarjaloul.mosaedalbae"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.omarjaloul.mosaedalbae"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }
}
