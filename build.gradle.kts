plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.hayday.autofarmer"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.hayday.autofarmer"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "0.5.0"
    }
}
