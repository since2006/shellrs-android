// Termux's terminal-emulator and terminal-view (Apache-2.0); UPSTREAM.md says where from and what changed
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.termux.view"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        // The upstream KeyHandlerTest uses only android.view.KeyEvent's constants
        unitTests.isReturnDefaultValues = true
    }

    lint {
        // Upstream code: its style is not changed here
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation(libs.androidx.annotation)
    testImplementation(libs.junit)
}
