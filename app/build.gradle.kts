plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val ciKeyStorePath = System.getenv("CI_DEBUG_KEYSTORE_PATH")
val ciKeyStorePassword = System.getenv("CI_DEBUG_KEYSTORE_PASSWORD")
val ciKeyPassword = System.getenv("CI_DEBUG_KEY_PASSWORD")
val ciKeyAlias = System.getenv("CI_DEBUG_KEY_ALIAS")

android {
    namespace = "at.cip.galleryshare"
    compileSdk = 35
    defaultConfig {
        applicationId = "at.cip.galleryshare"
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("CI_VERSION_CODE")?.toIntOrNull() ?: 1)
        versionName = "0.1." + (System.getenv("CI_VERSION_CODE") ?: "0")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "BUILD_REVISION", "\"${System.getenv("GITHUB_SHA")?.take(7) ?: "local"}\"")
    }
    buildFeatures { buildConfig = true }
    signingConfigs {
        if (!ciKeyStorePath.isNullOrBlank()) {
            create("ciDebug") {
                storeFile = file(ciKeyStorePath)
                storePassword = requireNotNull(ciKeyStorePassword) { "CI_DEBUG_KEYSTORE_PASSWORD missing" }
                keyAlias = requireNotNull(ciKeyAlias) { "CI_DEBUG_KEY_ALIAS missing" }
                keyPassword = requireNotNull(ciKeyPassword) { "CI_DEBUG_KEY_PASSWORD missing" }
            }
        }
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            if (!ciKeyStorePath.isNullOrBlank()) signingConfig = signingConfigs.getByName("ciDebug")
        }
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
}
