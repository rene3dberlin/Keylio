plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val stableKeystorePath = System.getenv("KEYSTORE_FILE")?.takeIf { it.isNotBlank() }

android {
    namespace = "de.keylio.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "de.keylio.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 200
        versionName = "2.0.0"
    }

    // When repository signing secrets are configured, use the same key for
    // every debug build so updates install over the previous version.
    if (stableKeystorePath != null) {
        signingConfigs {
            create("stable") {
                storeFile = file(stableKeystorePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
        buildTypes {
            getByName("debug") {
                signingConfig = signingConfigs.getByName("stable")
            }
        }
    }
}

kotlin { jvmToolchain(17) }
