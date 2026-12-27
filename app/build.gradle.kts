plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    val previewKey = providers.gradleProperty("galleryPreviewKey").orNull
    val previewCode = providers.gradleProperty("galleryPreviewCode").orNull?.toInt()
    namespace = "at.cip.galleryshare"
    compileSdk = 35
    defaultConfig {
        applicationId = "at.cip.galleryshare"
        minSdk = 26
        targetSdk = 35
        versionCode = if (previewKey != null) {
            requireNotNull(previewCode).also { require(it in 2..2100000000) }
        } else System.getenv("CI_VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    if (previewKey != null) {
        require(file(previewKey).isFile) { "Missing preview signing key" }
        signingConfigs.create("localPreview") {
            initWith(signingConfigs.getByName("debug"))
            storeFile = file(previewKey)
        }
        sourceSets.getByName("debug").res.srcDir("src/localPreview/res")
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            if (previewKey != null) {
                applicationIdSuffix = ".debug.pr14"
                signingConfig = signingConfigs.getByName("localPreview")
                versionNameSuffix = "-preview"
            }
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
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
}
