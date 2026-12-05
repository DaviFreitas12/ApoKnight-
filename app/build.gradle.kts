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
        versionCode = 6
        versionName = "1.1.0-soulknight"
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
