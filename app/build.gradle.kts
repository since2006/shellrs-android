import com.mikepenz.aboutlibraries.plugin.AboutLibrariesTask
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.aboutlibraries)
}

/**
 * The release key, never in the repository: from the environment (a release workflow's secrets),
 * else from keystore.properties beside this project (storeFile, storePassword, keyAlias,
 * keyPassword). Both distributions are signed with it, so that a copy from one updates over the
 * other; Google Play App Signing is given the same key. Without one, a release build is
 * debug-signed, only to install it and check R8.
 */
val releaseKey: Map<String, String>? = run {
    val environment = mapOf(
        "storeFile" to System.getenv("SHELLRS_KEYSTORE"),
        "storePassword" to System.getenv("SHELLRS_KEYSTORE_PASSWORD"),
        "keyAlias" to System.getenv("SHELLRS_KEY_ALIAS"),
        "keyPassword" to System.getenv("SHELLRS_KEY_PASSWORD"),
    )
    if (environment.values.all { !it.isNullOrEmpty() }) {
        return@run environment.mapValues { it.value!! }
    }
    val file = rootProject.file("keystore.properties")
    if (!file.exists()) {
        return@run null
    }
    val properties = Properties().apply { file.inputStream().use(::load) }
    listOf("storeFile", "storePassword", "keyAlias", "keyPassword").associateWith { properties.getProperty(it) ?: error("keystore.properties lacks $it") }
}

/** A Gradle property, as `-Pshellrs.<name>=…` sets it. */
fun setting(name: String): String? = (findProperty("shellrs.$name") as String?)?.takeIf { it.isNotEmpty() }

/**
 * The AdMob app and ad units, as iOS's (docs/ADS.md there): the repository has Google's test ones
 * only, so that no build from it reaches the real AdMob account. A release workflow gives the real
 * ones (-Pshellrs.admobAppId, -Pshellrs.bannerAdUnit, -Pshellrs.nativeAdUnit) to release builds;
 * a debug build always asks for test ads. -Pshellrs.noAds=true builds without ads (a fork's, or
 * for screenshots): no ad, no consent form, the SDK never started.
 */
object GoogleTestAds {
    const val APP = "ca-app-pub-3940256099942544~3347511713"
    const val BANNER = "ca-app-pub-3940256099942544/6300978111"
    const val NATIVE = "ca-app-pub-3940256099942544/2247696110"
}

val noAds = setting("noAds") == "true"

/**
 * The version, from version.properties: versionName is the release's, versionCode one more with every
 * release. -Pshellrs.versionName and -Pshellrs.versionCode stand in for them, to try updating.
 */
val versions = Properties().apply { rootProject.file("version.properties").inputStream().use(::load) }
val appVersion: String = setting("versionName") ?: versions.getProperty("versionName")
val appVersionCode: Int = (setting("versionCode") ?: versions.getProperty("versionCode")).toInt()

android {
    namespace = "com.shellrs.android"
    compileSdk = 37

    defaultConfig {
        // Fixed once published: the Keystore key is bound to it
        applicationId = "com.shellrs.android"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersion
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    signingConfigs {
        if (releaseKey != null) {
            create("release") {
                storeFile = rootProject.file(releaseKey.getValue("storeFile"))
                storePassword = releaseKey.getValue("storePassword")
                keyAlias = releaseKey.getValue("keyAlias")
                keyPassword = releaseKey.getValue("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (releaseKey != null) "release" else "debug")
            buildConfigField("String", "UPDATE_URL", "\"\"")
            buildConfigField("String", "UPDATE_TEST_KEY", "\"\"")
            buildConfigField("boolean", "UMP_DEBUG_EEA", "false")
            buildConfigField("boolean", "INTENT_INSTALLER", "false")
            // The SDK reads the app's id when the app starts, ads or not.
            manifestPlaceholders["admobAppId"] = setting("admobAppId") ?: GoogleTestAds.APP
            buildConfigField("String", "BANNER_AD_UNIT", "\"${if (noAds) "" else setting("bannerAdUnit") ?: GoogleTestAds.BANNER}\"")
            buildConfigField("String", "NATIVE_AD_UNIT", "\"${if (noAds) "" else setting("nativeAdUnit") ?: GoogleTestAds.NATIVE}\"")
        }
        debug {
            // To try updating against a server of one's own: a manifest address in place of
            // dl.shellrs.com's, and the minisign public key it is signed with. A release build
            // has neither.
            buildConfigField("String", "UPDATE_URL", "\"${setting("updateUrl") ?: ""}\"")
            buildConfigField("String", "UPDATE_TEST_KEY", "\"${setting("updateTestKey") ?: ""}\"")
            // Updates opened in the system's installer, as on Xiaomi's phones: -Pshellrs.intentInstaller=true.
            buildConfigField("boolean", "INTENT_INSTALLER", "${setting("intentInstaller") == "true"}")
            // Google's consent form as a user in the EEA sees it, to try it: -Pshellrs.umpDebugEea=true.
            buildConfigField("boolean", "UMP_DEBUG_EEA", "${setting("umpDebugEea") == "true"}")
            // Test ads only: they may be tapped, and count for no one.
            manifestPlaceholders["admobAppId"] = GoogleTestAds.APP
            buildConfigField("String", "BANNER_AD_UNIT", "\"${if (noAds) "" else GoogleTestAds.BANNER}\"")
            buildConfigField("String", "NATIVE_AD_UNIT", "\"${if (noAds) "" else GoogleTestAds.NATIVE}\"")
        }
    }

    // Where a copy comes from. The same app either way (one applicationId, one key), so either
    // updates over the other and nothing is lost switching.
    flavorDimensions += "distribution"
    productFlavors {
        // Google Play: it updates the app itself, and allows no other way; this copy has no code
        // that downloads or installs packages, nor the permission to.
        create("play") {
            dimension = "distribution"
        }
        // shellrs.com or GitHub: updates itself from dl.shellrs.com, as the desktop does.
        create("direct") {
            dimension = "distribution"
            // A beta follows the beta channel, which also gets every stable release.
            buildConfigField("String", "UPDATE_CHANNEL", if ("-" in appVersion) "\"beta\"" else "\"stable\"")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    androidResources {
        // values/ is Chinese (the source language and the fallback), values-en/ English. The
        // libraries' zh-rCN is kept too: without a Chinese locale in the APK, Android takes the
        // unqualified values/ for English and picks values-en for someone who reads 中文 then English.
        localeFilters += listOf("zh-rCN", "en")
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.all {
            // JVM tests load the host build of the core that scripts/build-core.sh copies in
            it.systemProperty("jna.library.path", rootProject.file("core/host").absolutePath)
            // ServerTests run only against the servers these name (see docs/DEVELOPMENT.md); naming one runs them again
            for (name in listOf("SHELLRS_TEST_SSH", "SHELLRS_TEST_SSH_TARGET", "SHELLRS_TEST_SOCKS")) {
                it.inputs.property(name, System.getenv(name) ?: "")
            }
            for ((name, value) in System.getenv().filterKeys { name -> name.startsWith("SHELLRS_TEST_") }) {
                it.environment(name, value)
            }
            // OpenSourceTest reads the Gradle dependencies' licenses, as the AboutLibraries plugin lists them for the variant
            val variant = it.name.removePrefix("test").removeSuffix("UnitTest")
            val list = tasks.named<AboutLibrariesTask>("prepareLibraryDefinitions$variant")
                .flatMap { task -> task.outputDirectory.file("raw/aboutlibraries.json") }
            it.inputs.file(list)
            it.jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-Dshellrs.aboutlibraries=${list.get().asFile.path}") })
        }
    }
}

aboutLibraries {
    // The licenses as the POMs name them, nothing fetched while building: so without their texts,
    // which the app takes from assets/license-texts
    offlineMode = true
    collect {
        // A BOM ships nothing
        includePlatform = false
    }
    library {
        requireLicense = true
        // Its POM names no license; scripts/licenses.py lists it with the core's crates, as
        // rustls-platform-verifier-android, the crate this AAR comes in
        exclusionPatterns.add(Regex("org\\.rustls:rustls-platform-verifier").toPattern())
        // Google's ads SDK and consent form, and the Play services they bring: not open source
        // (the Android Software Development Kit License), so not among the open-source licenses
        exclusionPatterns.add(Regex("com\\.google\\.android\\.(gms|ump|play):.*").toPattern())
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":terminal"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.work.runtime)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.reorderable)
    implementation(libs.kotlinx.serialization.json)
    // Setup codes: ZXing makes and reads the QR code, CameraX gives it the frames (no Google services needed)
    implementation(libs.zxing.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.compose)
    implementation(libs.markdown.renderer.m3)
    implementation(libs.play.services.ads)
    implementation(libs.user.messaging.platform)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // JNA for the JVM (with the macOS and Linux jnidispatch); the app uses :core's AAR
    testImplementation(libs.jna)

    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
