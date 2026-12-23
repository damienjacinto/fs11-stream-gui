plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "io.github.damienjacinto.fs11"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.damienjacinto.fs11"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.coroutines.android)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.hls)
    implementation(libs.media3.ui)

    testImplementation(libs.junit)
    testImplementation(libs.json) // Android's own org.json is only a stub in unit tests
}
