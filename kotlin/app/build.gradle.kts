plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.workoutwarden"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.workoutwarden"
        minSdk = 24
        targetSdk = 36
        versionCode = 41
        versionName = "3.0.0-dev.1"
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
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("warden")
        }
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
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
