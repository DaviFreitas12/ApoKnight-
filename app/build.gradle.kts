plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.cinzaechumbo.game"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.cinzaechumbo.game"
        minSdk = 24
        targetSdk = 34
        versionCode = 8
        versionName = "1.3.0-wasteland"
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

dependencies {
}
