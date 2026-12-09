plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "de.keylio.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "de.keylio.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "0.2.0"
    }
}

kotlin { jvmToolchain(17) }
