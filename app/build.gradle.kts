plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.nflticker"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.nflticker"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "0.1-poc"
    }
    // A throwaway debug key kept in the repo, so that every build can install over the last one.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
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
    implementation("androidx.work:work-runtime-ktx:2.9.0")
}
