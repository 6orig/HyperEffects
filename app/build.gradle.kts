plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.hypereffects.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.hypereffects.app"
        minSdk = 28
        targetSdk = 35
        versionCode = 11
        versionName = "5.2.1"
    }

    signingConfigs {
        create("release") {
            // Set KEYSTORE_FILE and friends to sign with a private key. The bundled key is public:
            // it only keeps the signature stable so each build installs over the previous one.
            val custom = System.getenv("KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
            storeFile = custom?.let { file(it) } ?: file("signing/public-build-key.p12")
            storePassword = if (custom != null) System.getenv("KEYSTORE_PASSWORD") else "hypereffects"
            keyAlias = if (custom != null) System.getenv("KEY_ALIAS") else "hypereffects"
            keyPassword = if (custom != null) System.getenv("KEY_PASSWORD") else "hypereffects"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint {
        // World-readable prefs are how LSPosed modules share settings with their hooks.
        disable += "WorldReadableFiles"
        checkReleaseBuilds = false
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    compileOnly(project(":xposed-stubs"))

    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("com.airbnb.android:lottie-compose:6.6.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
