plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release builds take their version from the git tag (v1.2.3), passed in by CI.
val releaseVersion: String = (System.getenv("JETPAD_VERSION") ?: "0.0.0").removePrefix("v")
val versionParts = releaseVersion.split("-")[0].split(".").map { it.toIntOrNull() ?: 0 } + listOf(0, 0, 0)
val computedVersionCode = versionParts[0] * 10000 + versionParts[1] * 100 + versionParts[2]

android {
    namespace = "io.github.tinytom21.jetpad"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "io.github.tinytom21.jetpad"
        minSdk = 28
        targetSdk = 36
        versionCode = maxOf(computedVersionCode, 1)
        versionName = releaseVersion
        // Modern phones and tablets (including the Galaxy S23) are all 64-bit ARM; leaving
        // the other chip types out keeps the APK about a quarter of the size.
        // Extra chip types can be added for testing, e.g. -Pjetpad.abis=arm64-v8a,x86_64 for an emulator.
        ndk {
            abiFilters += (project.findProperty("jetpad.abis") as String? ?: "arm64-v8a").split(",")
        }
    }

    signingConfigs {
        val keystorePath = System.getenv("JETPAD_KEYSTORE")
        if (keystorePath != null && file(keystorePath).exists()) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("JETPAD_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("JETPAD_KEY_ALIAS")
                keyPassword = System.getenv("JETPAD_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    // Menu icons (the release build keeps only the ones used).
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    implementation("io.github.webrtc-sdk:android:150.7871.10")
    implementation("com.squareup.okhttp3:okhttp:5.5.1")

    testImplementation("junit:junit:4.13.2")
    // Android's built-in org.json is stubbed out in local unit tests; use the real one there.
    testImplementation("org.json:json:20261213")
}
