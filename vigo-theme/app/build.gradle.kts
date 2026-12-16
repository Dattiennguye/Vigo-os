plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.vigo.themeinstaller"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.vigo.themeinstaller"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Signed with the debug key so the APK installs directly without a keystore.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    androidResources {
        noCompress += "mtz"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}
