plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

fun String.asBuildConfigString(): String =
    "\"${replace("\\", "\\\\").replace("\"", "\\\"")}\""

android {
    namespace = "io.ahara.airwave"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.ahara.airwave"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "0.3.0"

        val cognitoAuthDomain =
            providers.gradleProperty("AIRWAVE_COGNITO_AUTH_DOMAIN").orNull
                ?: System.getenv("AIRWAVE_COGNITO_AUTH_DOMAIN")
                ?: "auth.services.ahara.io"
        val cognitoClientId =
            providers.gradleProperty("AIRWAVE_COGNITO_CLIENT_ID").orNull
                ?: System.getenv("AIRWAVE_COGNITO_CLIENT_ID")
                ?: "4m2i6475jp25pfopefcads5je0"
        buildConfigField("String", "COGNITO_AUTH_DOMAIN", cognitoAuthDomain.asBuildConfigString())
        buildConfigField("String", "COGNITO_CLIENT_ID", cognitoClientId.asBuildConfigString())
    }

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        create("release") {
            val storeFilePath = System.getenv("ANDROID_SIGNING_STORE_FILE")
            if (!storeFilePath.isNullOrBlank()) {
                storeFile = file(storeFilePath)
                storePassword = System.getenv("ANDROID_SIGNING_STORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_SIGNING_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (!System.getenv("ANDROID_SIGNING_STORE_FILE").isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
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
