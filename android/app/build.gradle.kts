plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "uk.co.ekult.around"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "uk.co.ekult.around"
        // Only for the moto g55 (Android 16).
        minSdk = 36
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"
        // The map has native code: only the one for this phone.
        ndk { abiFilters += "arm64-v8a" }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        // A second app next to the real one, for disguised scans (tools/disguise.py): the real ones are never touched.
        create("demo") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".demo"
        }
    }

    buildFeatures {
        compose = true
    }

    // The log does nothing in unit tests.
    testOptions { unitTests.isReturnDefaultValues = true }

    // Timber would be one more library for a few lines; other phones and Chromebooks are not meant.
    lint { disable += setOf("LogNotTimber", "ChromeOsAbiSupport") }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.maplibre)

    testImplementation(libs.junit)
}
