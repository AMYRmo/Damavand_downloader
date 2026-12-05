plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

// Release signing is optional and never committed: pass the keystore via
// Gradle properties (-Pddl.signing.storeFile=... or ~/.gradle/gradle.properties)
// or the DDL_KEYSTORE_FILE / DDL_KEYSTORE_PASSWORD / DDL_KEY_ALIAS /
// DDL_KEY_PASSWORD environment variables (used by CI when the repo secrets
// exist). Without them the release APK stays unsigned, as in v1.0.0.
fun signingValue(prop: String, env: String): String? =
    (project.findProperty(prop) as String?)?.takeIf { it.isNotBlank() }
        ?: System.getenv(env)?.takeIf { it.isNotBlank() }

val ddlStoreFile = signingValue("ddl.signing.storeFile", "DDL_KEYSTORE_FILE")
val ddlStorePassword = signingValue("ddl.signing.storePassword", "DDL_KEYSTORE_PASSWORD")
val ddlKeyAlias = signingValue("ddl.signing.keyAlias", "DDL_KEY_ALIAS")
val ddlKeyPassword = signingValue("ddl.signing.keyPassword", "DDL_KEY_PASSWORD")
val hasReleaseSigning = ddlStoreFile != null && file(ddlStoreFile).isFile &&
    ddlStorePassword != null && ddlKeyAlias != null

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

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(ddlStoreFile!!)
                storePassword = ddlStorePassword
                keyAlias = ddlKeyAlias
                keyPassword = ddlKeyPassword ?: ddlStorePassword
            }
        }
    }

    buildTypes {
        release {
            // R8/minify deliberately OFF for v1: the app is small, the
            // download engine is a bundled native binary, and an unproven
            // minify step is not worth a launch failure on the first build.
            isMinifyEnabled = false
            isShrinkResources = false
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("release")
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
        resources {
            excludes += listOf("/META-INF/{AL2.0,LGPL2.1}")
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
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
    // Coil 3 ships without a network fetcher: without this artifact every
    // http(s) thumbnail silently failed to load in v1.0.0.
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.0.4")
    implementation("androidx.documentfile:documentfile:1.0.1")

    // Built-in player: Media3 ExoPlayer + MediaSession (background audio).
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-session:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")

    // yt-dlp engine: youtubedl-android 0.18.1 bundles yt-dlp 2025.11.12
    // plus Python 3.8; the ffmpeg artifact adds ffmpeg for audio
    // extraction (mp3/m4a) and merging video+audio. See README for the engine choice.
    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1")
    // Optional aria2c external downloader (Settings -> aria2c).
    implementation("io.github.junkfood02.youtubedl-android:aria2c:0.18.1")

    // Torrents (1.3.0): libtorrent4j = libtorrent 2.1 + Java
    // bindings. The -android-* jars only carry the native libtorrent4j.so
    // per ABI (arm64 for the arm64 APK, arm for the armeabi-v7a split).
    implementation("org.libtorrent4j:libtorrent4j:2.1.0-39")
    implementation("org.libtorrent4j:libtorrent4j-android-arm64:2.1.0-39")
    implementation("org.libtorrent4j:libtorrent4j-android-arm:2.1.0-39")

    testImplementation("junit:junit:4.13.2")
}
