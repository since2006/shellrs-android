// ShellRS's Rust core (shell-rs's crates/shellrs-mobile): the generated Kotlin bindings and the
// jniLibs are copied in by scripts/build-core.sh, not checked in; the shell-rs commit is in core-revision
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.shellrs.core"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
        ndk {
            // The core is built for these two only
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(libs.jna) { artifact { type = "aar" } }
    api(libs.kotlinx.coroutines.android)
    // After Tls.setUp, the core has the system check HTTPS certificates through it, over JNI
    implementation(libs.rustls.platform.verifier)
}
