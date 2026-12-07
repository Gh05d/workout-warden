plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.workoutwarden"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.workoutwarden"
        // The app only runs on the user's Pixel (Android 17); no backports for old Androids.
        minSdk = 36
        targetSdk = 36
        versionCode = 54
        versionName = "3.3.0"
    }

    signingConfigs {
        // The key of every release since the RN app (android/app/debug.keystore until 3.0.0).
        // An update signed with any other key fails to install; switching keys means
        // uninstall = losing warden.db.
        create("warden") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            // Dev copy next to the real app on the phone: own data, debuggable (run-as works).
            applicationIdSuffix = ".kt"
            signingConfig = signingConfigs.getByName("warden")
        }
        release {
            // The real app since 3.0.0 (Phase 6 cutover): installs over com.workoutwarden.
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

tasks.withType<Test>().configureEach {
    // Robolectric runs the app at its minSdk (36); SDK 36 sandboxes need Java 21+. Tests run on
    // the newest LTS (downloaded by the foojay resolver); app code still compiles for Java 17.
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    // Robolectric's FileDescriptor interceptor (native SQLite) reaches into JDK internals.
    jvmArgs("--add-exports=java.base/jdk.internal.access=ALL-UNNAMED", "--add-opens=java.base/java.io=ALL-UNNAMED")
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
