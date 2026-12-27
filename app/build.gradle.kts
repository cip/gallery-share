plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    val ciCode = System.getenv("CI_VERSION_CODE")?.toInt()
    namespace = "at.cip.galleryshare"
    compileSdk = 35
    defaultConfig {
        applicationId = "at.cip.galleryshare"
        minSdk = 26
        targetSdk = 35
        versionCode = ciCode ?: 1
        versionName = "0.1.${ciCode ?: 0}"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    // Keys come from protected storage only, see ADR 0004. Without them, debug uses Android's default
    // key and release stays unsigned.
    fun signing(variant: String) = System.getenv("${variant.uppercase()}_KEYSTORE_PATH")?.takeIf { it.isNotEmpty() }?.let { path ->
        val secret = requireNotNull(System.getenv("${variant.uppercase()}_KEYSTORE_PASSWORD")) { "Missing $variant key password" }
        signingConfigs.create("${variant}Key") {
            storeFile = file(path)
            storeType = "PKCS12"
            storePassword = secret
            keyAlias = "gallery-share-$variant"
            keyPassword = secret
        }
    }
    // Each variant installs side by side. Its name, icon colour and letter are in src/<variant>/res.
    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            signing("debug")?.let { signingConfig = it }
        }
        create("local") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".local"
            versionNameSuffix = "-local"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "debug"
        }
        create("deviceTest") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".devicetest"
            versionNameSuffix = "-test"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "debug"
        }
        release {
            isMinifyEnabled = false
            signing("release")?.let { signingConfig = it }
        }
    }
    // Instrumentation tests may uninstall their target, so they never run against an everyday app.
    testBuildType = "deviceTest"
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
}
