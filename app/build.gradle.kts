plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.amyrmo.ddl"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.amyrmo.ddl"
        minSdk = 26
        targetSdk = 36
        versionCode = (project.property("ddl.versionCode") as String).toInt()
        versionName = project.property("ddl.versionName") as String
        vectorDrawables { useSupportLibrary = true }
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            // R8/minify deliberately OFF for v1: the app is small, the
            // download engine is a bundled native binary, and an unproven
            // minify step is not worth a launch failure on the first build.
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = true
        }
    }
}

dependencies {
    // Compose BOM 2024.09.00 is the proven pin from Damavand: material3
    // stays on the BOM version. Do NOT pin material3 to a newer version —
    // a 1.5.0 pin once pulled Compose 1.12 and broke the whole build.
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation-layout")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.0")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.room:room-runtime:2.7.1")
    implementation("androidx.room:room-ktx:2.7.1")
    ksp("androidx.room:room-compiler:2.7.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("io.coil-kt.coil3:coil-compose:3.0.4")

    // yt-dlp engine: youtubedl-android 0.18.1 bundles yt-dlp 2025.11.12
    // plus Python 3.8; the ffmpeg artifact adds ffmpeg for audio
    // extraction (mp3/m4a). See README for the engine choice.
    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1")
}
