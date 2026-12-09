import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val secretsProps = Properties().apply {
    val file = rootProject.file("secrets.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

val releaseKeyProps = Properties().apply {
    val file = rootProject.file("release-key.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

fun buildConfigString(value: String): String {
    val escaped = value.replace("\\", "\\\\").replace("\"", "\\\"")
    return "\"$escaped\""
}

val hasReleaseSigning = listOf("storeFile", "storePassword", "keyAlias", "keyPassword").all {
    !releaseKeyProps.getProperty(it).isNullOrBlank()
}

android {
    namespace = "com.flotalamacarena.telemetry"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.flotalamacarena.telemetry"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(releaseKeyProps.getProperty("storeFile"))
                storePassword = releaseKeyProps.getProperty("storePassword")
                keyAlias = releaseKeyProps.getProperty("keyAlias")
                keyPassword = releaseKeyProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            val prodUrl = secretsProps.getProperty("PRODUCTION_SERVER_URL")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: "https://inventario.flotalamacarena.com"
            val prodApiKey = secretsProps.getProperty("DEVICE_TELEMETRY_API_KEY")
                ?.trim()
                ?: ""
            buildConfigField("String", "DEFAULT_SERVER_URL", buildConfigString(prodUrl))
            buildConfigField("String", "DEFAULT_API_KEY", buildConfigString(prodApiKey))
            buildConfigField("boolean", "REQUIRE_HTTPS", "true")
        }
        debug {
            isMinifyEnabled = false
            applicationIdSuffix = ".debug"
            val debugApiKey = secretsProps.getProperty("DEVICE_TELEMETRY_API_KEY_DEBUG")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: "flm-telemetry-secret-key-2026"
            buildConfigField("String", "DEFAULT_SERVER_URL", buildConfigString("http://localhost:3000"))
            buildConfigField("String", "DEFAULT_API_KEY", buildConfigString(debugApiKey))
            buildConfigField("boolean", "REQUIRE_HTTPS", "false")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    // AndroidX Core y AppCompat
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")

    // Android Jetpack WorkManager (Daemon resiliente en segundo plano)
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    // Almacenamiento Cifrado (Android Keystore / EncryptedSharedPreferences)
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // Proveedor de Ubicación Google Fused (Híbrido)
    implementation("com.google.android.gms:play-services-location:21.3.0")

    // Cliente HTTP Ligero y Corrutinas
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Pruebas Unitarias
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
}
