plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Releases take their version from the tag: vMAJOR.MINOR.PATCH.
val version = System.getenv("VERSION_NAME")?.removePrefix("v")?.takeIf { it.isNotBlank() } ?: "1.0.0"
val (major, minor, patch) = version.substringBefore('-').split('.').map { it.toInt() }
check(minor < 1000 && patch < 1000) { "Minor and patch versions must be below 1000" }
val officialRepo = "CarlosPeterDev/phone-use"
val officialCert = rootProject.file("signing/official-cert-sha256.txt").takeIf { it.exists() }?.readText()?.trim() ?: ""
val keystorePath: String? = System.getenv("ANDROID_KEYSTORE_FILE")

android {
    namespace = "dev.carlospeter.phoneuse"
    compileSdk = 36
    defaultConfig {
        // Forks: change the id and the update repository here (see docs/FORKING.md).
        applicationId = "dev.carlospeter.phoneuse"
        minSdk = 30
        targetSdk = 36
        versionCode = major * 1_000_000 + minor * 1000 + patch
        versionName = version
        buildConfigField("String", "UPDATE_REPO", "\"$officialRepo\"")
        buildConfigField("String", "OFFICIAL_CERT", "\"$officialCert\"")
    }
    signingConfigs {
        // A public key, only so that development builds update over each other.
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
        }
        // Without a keystore the release build is left unsigned; it is never signed with another key.
        release { signingConfig = signingConfigs.findByName("official") }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildFeatures { compose = true; buildConfig = true }
    packaging { resources { excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF" } }
    dependenciesInfo { includeInApk = false; includeInBundle = false }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":device"))
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.21.0")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
