plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.audiohub.phone"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.audiohub.phone"
        minSdk = 24            // Android 7.0+. Capturing phone audio needs Android 10+; the microphone works on all.
        targetSdk = 34
        versionCode = 24
        versionName = "2.3.1"
    }

    applicationVariants.all {
        outputs.all {
            val out = this as com.android.build.gradle.internal.api.BaseVariantOutputImpl
            out.outputFileName = "Audio Hub.apk"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

// No third-party libraries: the app uses only the Android platform APIs.
