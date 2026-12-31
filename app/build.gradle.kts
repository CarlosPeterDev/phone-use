plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Releases take their version from the tag: vMAJOR.MINOR.PATCH. Keep the default at the newest release or above,
// or test builds offer that release as an update and the prompt covers the screens under test.
val version = System.getenv("VERSION_NAME")?.removePrefix("v")?.takeIf { it.isNotBlank() } ?: "2.7.1"
val (major, minor, patch) = version.substringBefore('-').split('.').map { it.toInt() }
check(minor < 1000 && patch < 1000) { "Minor and patch versions must be below 1000" }
val officialCert = rootProject.file("signing/official-cert-sha256.txt").readText().trim()
val keystorePath: String? = System.getenv("ANDROID_KEYSTORE_FILE")

android {
    namespace = "dev.carlospeter.phoneuse"
    compileSdk = 36
    defaultConfig {
        // The same id and key as the earlier app, so an installed copy can update in place.
        applicationId = "dev.carlospeter.phoneuse"
        minSdk = 29
        targetSdk = 35
        versionCode = major * 1_000_000 + minor * 1000 + patch
        versionName = version
        buildConfigField("String", "UPDATE_REPO", "\"CarlosPeterDev/phone-use\"")
        buildConfigField("String", "OFFICIAL_CERT", "\"$officialCert\"")
    }
    signingConfigs {
        getByName("debug") { storeFile = rootProject.file("signing/debug.keystore") }
        if (!keystorePath.isNullOrBlank()) create("official") {
            storeFile = file(keystorePath)
            storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("ANDROID_KEY_ALIAS")
            keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
        }
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        }
        release {
            signingConfig = signingConfigs.findByName("official")
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildFeatures { compose = true; buildConfig = true; aidl = true }
    // cloudflared is run as a program, so it must be extracted to disk at install time.
    packaging {
        jniLibs { useLegacyPackaging = true }
        resources { excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF" }
    }
    dependenciesInfo { includeInApk = false; includeInBundle = false }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    // Pairing with this phone's own Wireless debugging. Licences: docs/THIRD_PARTY.md
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1")
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    implementation("org.bouncycastle:bcpkix-jdk15to18:1.81")
}
