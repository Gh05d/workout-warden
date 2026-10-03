plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Only the Phase 6 cutover build (`-Pcutover`) may produce the real
// com.workoutwarden package; everything before that carries the .kt suffix.
val cutover = providers.gradleProperty("cutover").isPresent

android {
    namespace = "com.workoutwarden"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.workoutwarden"
        minSdk = 24
        targetSdk = 36
        versionCode = 49
        versionName = "3.0.0-dev.10"
        buildConfigField("boolean", "CUTOVER", cutover.toString())
    }

    signingConfigs {
        // Same key the RN app has always been released with (android/app/debug.keystore).
        // The Phase 6 cutover installs over the RN app, which only works with this key.
        create("warden") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            // Lives next to the RN app on the phone until the cutover.
            applicationIdSuffix = ".kt"
            signingConfig = signingConfigs.getByName("warden")
        }
        release {
            // Same .kt package as debug until the cutover: an accidental install
            // can never replace the RN app (going back would mean uninstalling).
            if (!cutover) applicationIdSuffix = ".kt"
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("warden")
        }
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.navigation.testing)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
}
