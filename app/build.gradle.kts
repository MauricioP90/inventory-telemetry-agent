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

    flavorDimensions += "brand"
    productFlavors {
        create("flm") {
            dimension = "brand"
            applicationId = "com.flotalamacarena.telemetry"
            val flmProdUrl = secretsProps.getProperty("PRODUCTION_SERVER_URL")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: "https://inventario.flotalamacarena.com"
            val flmSalt = secretsProps.getProperty("ADMIN_SALT")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: "FLM_TELEMETRY_SALT_2026_MACARENA"
            val flmHash = secretsProps.getProperty("ADMIN_HASH")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: "85f7c912e02e64abe758c264adaa3140cfd57f18e20ec71ee3777c1b2770472c"

            buildConfigField("String", "BRAND_NAME", buildConfigString("Flota La Macarena"))
            buildConfigField("String", "DEFAULT_DEVICE_LABEL", buildConfigString("FLM-DEVICE"))
            buildConfigField("String", "PROD_SERVER_URL", buildConfigString(flmProdUrl))
            buildConfigField("String", "PREFS_NAME", buildConfigString("macarena_telemetry_secure_prefs"))
            buildConfigField("String", "FALLBACK_PREFS_NAME", buildConfigString("macarena_telemetry_fallback_prefs"))
            buildConfigField("String", "WORK_NAME_PERIODIC", buildConfigString("macarena_telemetry_periodic_work"))
            buildConfigField("String", "WORK_NAME_ONETIME", buildConfigString("macarena_telemetry_onetime_work"))
            buildConfigField("String", "ADMIN_SALT", buildConfigString(flmSalt))
            buildConfigField("String", "ADMIN_HASH", buildConfigString(flmHash))
        }
        create("generic") {
            dimension = "brand"
            applicationId = secretsProps.getProperty("WHITE_LABEL_APP_ID")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: "com.telemetry.agent"
            val wlBrand = secretsProps.getProperty("WHITE_LABEL_BRAND_NAME")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: "Enterprise Telemetry"
            val wlProdUrl = secretsProps.getProperty("WHITE_LABEL_SERVER_URL")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: "https://telemetry.empresa.com"
            val wlSalt = secretsProps.getProperty("WHITE_LABEL_ADMIN_SALT")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: "CORP_TELEMETRY_SALT_2026"
            val wlHash = secretsProps.getProperty("WHITE_LABEL_ADMIN_HASH")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: "ac95ff0e6cb34a0c6003a41648fc7dbc67b7eccf434a22e535e35a51f601eb8f"

            buildConfigField("String", "BRAND_NAME", buildConfigString(wlBrand))
            buildConfigField("String", "DEFAULT_DEVICE_LABEL", buildConfigString("CORP-DEVICE"))
            buildConfigField("String", "PROD_SERVER_URL", buildConfigString(wlProdUrl))
            buildConfigField("String", "PREFS_NAME", buildConfigString("telemetry_secure_prefs"))
            buildConfigField("String", "FALLBACK_PREFS_NAME", buildConfigString("telemetry_fallback_prefs"))
            buildConfigField("String", "WORK_NAME_PERIODIC", buildConfigString("telemetry_periodic_work"))
            buildConfigField("String", "WORK_NAME_ONETIME", buildConfigString("telemetry_onetime_work"))
            buildConfigField("String", "ADMIN_SALT", buildConfigString(wlSalt))
            buildConfigField("String", "ADMIN_HASH", buildConfigString(wlHash))
        }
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
            val prodApiKey = secretsProps.getProperty("DEVICE_TELEMETRY_API_KEY")
                ?.trim()
                ?: ""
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

    // Lector QR ligero offline (sin dependencia obligatoria de Play Services)
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")

    // Pruebas Unitarias
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
}
