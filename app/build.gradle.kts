plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.to3gp"
    compileSdk = 34

    defaultConfig {
        applicationId = "app.to3gp.converter"  // change to your own unique ID (Play rejects com.example.*)
        minSdk = 29
        targetSdk = 34
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionName = "1.0." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
        ndk { abiFilters += "arm64-v8a" }
    }

    signingConfigs {
        // Static key committed in the repo: keeps the signature the same on every
        // build, so new APKs install over the old one without uninstalling.
        create("static") {
            storeFile = rootProject.file("keystore/to3gp-static.p12")
            storePassword = "to3gp-static"
            keyAlias = "to3gp"
            keyPassword = "to3gp-static"
            storeType = "pkcs12"
        }
        // Your own private key from GitHub secrets (used for Play Store uploads)
        create("release") {
            val ks = System.getenv("KEYSTORE_FILE")
            if (ks != null) {
                storeFile = file(ks)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("static")
        }
        release {
            isMinifyEnabled = false
            signingConfig = if (System.getenv("KEYSTORE_FILE") != null)
                signingConfigs.getByName("release")
            else
                signingConfigs.getByName("static")
        }
    }

    lint { checkReleaseBuilds = false }

    // Extract libffmpeg.so to the app's native lib dir so it can be executed
    packaging { jniLibs { useLegacyPackaging = true } }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
