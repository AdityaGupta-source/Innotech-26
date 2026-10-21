plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.scamurai.app"
    compileSdk = 35

    val configuredBackendUrl = (project.findProperty("AI_BACKEND_URL") as String?)
        ?.replace("\\", "\\\\")
        ?.replace("\"", "\\\"")
        ?: ""

    defaultConfig {
        applicationId = "com.scamurai.app"
        minSdk = 23
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
        // Configure with -PAI_BACKEND_URL=https://your-secure-backend.example/analyze.
        buildConfigField("String", "AI_BACKEND_URL", "\"$configuredBackendUrl\"")
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}
