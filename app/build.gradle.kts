plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Todas las variantes APK deben usar la misma keystore persistente.
// No se permite fallback a la clave debug efímera.
val stableKeystorePath = System.getenv("ANIMEMUSIC_KEYSTORE_PATH")
val stableStorePassword = System.getenv("ANIMEMUSIC_KEYSTORE_PASSWORD")
val stableKeyAlias = System.getenv("ANIMEMUSIC_KEY_ALIAS")
val stableKeyPassword = System.getenv("ANIMEMUSIC_KEY_PASSWORD")

if (listOf(stableKeystorePath, stableStorePassword, stableKeyAlias, stableKeyPassword)
        .any { it.isNullOrBlank() }) {
    throw GradleException(
        "Firma persistente obligatoria: configura ANIMEMUSIC_KEYSTORE_PATH, " +
            "ANIMEMUSIC_KEYSTORE_PASSWORD, ANIMEMUSIC_KEY_ALIAS y ANIMEMUSIC_KEY_PASSWORD."
    )
}

android {
    namespace = "com.ercris.animemusic"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.ercris.animemusic.next"
        minSdk = 23
        targetSdk = 35
        versionCode = 64
        versionName = "0.64-beta"
    }
    signingConfigs {
        create("stable") {
            storeFile = file(stableKeystorePath!!)
            storePassword = stableStorePassword!!
            keyAlias = stableKeyAlias!!
            keyPassword = stableKeyPassword!!
        }
    }
    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("stable")
        }
        getByName("release") {
            signingConfig = signingConfigs.getByName("stable")
            isMinifyEnabled = false
        }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material:material-icons-core")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    testImplementation("junit:junit:4.13.2")
}
