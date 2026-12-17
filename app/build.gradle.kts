plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.hexbot.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.hexbot.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 19
        versionName = "0.10.1"
    }

    // Optional stable signing key. It is read from environment variables, which GitHub
    // Actions fills from GitHub Secrets. Nothing secret is ever stored in this repo.
    val keystorePath: String? = System.getenv("HEXBOT_KEYSTORE")
    if (!keystorePath.isNullOrEmpty() && file(keystorePath).exists()) {
        signingConfigs {
            create("hexbot") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("HEXBOT_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("HEXBOT_KEY_ALIAS")
                keyPassword = System.getenv("HEXBOT_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfigs.findByName("hexbot")?.let { signingConfig = it }
        }
        getByName("release") {
            isMinifyEnabled = false
            signingConfigs.findByName("hexbot")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    // Offline speech recognition (Apache 2.0, no API key needed)
    implementation("com.alphacephei:vosk-android:0.3.47")
    implementation("net.java.dev.jna:jna:5.13.0@aar")

    // Reads web pages for search and summaries (MIT, no API key)
    implementation("org.jsoup:jsoup:1.17.2")
}
