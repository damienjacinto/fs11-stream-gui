plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Set by the release workflow: the version, like 0.3.18, and the key to sign with
val version: String? = System.getenv("FS11_VERSION")
val keystore: String? = System.getenv("FS11_KEYSTORE")

/** The last tag, like 0.3.18, or 0.3.18+dev if the source has changed since. */
fun sourceVersion(): String {
    val described = runCatching {
        providers.exec {
            commandLine("git", "describe", "--tags", "--match", "v*", "--dirty")
            isIgnoreExitValue = true
        }.standardOutput.asText.get().trim()
    }.getOrDefault("")
    val (number, changes) = Regex("""v(\d+\.\d+\.\d+)(.*)""").matchEntire(described)?.destructured ?: return "dev"
    return if (changes.isEmpty()) number else "$number+dev"
}

/** 0.3.18 is 318: Android only installs an update if its number is higher. */
fun versionNumber(name: String): Int {
    val parts = Regex("""(\d+)\.(\d{1,2})\.(\d{1,2})""").matchEntire(name) ?: error("Not a version: $name")
    val (major, minor, patch) = parts.destructured
    return major.toInt() * 10_000 + minor.toInt() * 100 + patch.toInt()
}

android {
    namespace = "io.github.damienjacinto.fs11"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.damienjacinto.fs11"
        minSdk = 26
        targetSdk = 36
        versionCode = version?.let(::versionNumber) ?: 1
        versionName = version ?: sourceVersion()
    }

    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = file(keystore)
                storePassword = System.getenv("FS11_KEYSTORE_PASSWORD")
                keyAlias = "fs11"
                keyPassword = storePassword // always the same in this kind of file
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") // unsigned without a key
        }
    }

    lint {
        checkReleaseBuilds = false // lintDebug checks the same code
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.activity.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil.network)
    implementation(libs.compose.foundation)
    implementation(libs.coroutines.android)
    implementation(libs.jsoup)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.hls)
    implementation(libs.media3.ui)
    implementation(libs.tv.material)

    testImplementation(libs.junit)
    testImplementation(libs.json) // Android's own org.json is only a stub in unit tests
}
