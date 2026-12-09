plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val stableKeystorePath = System.getenv("ANIMEMUSIC_KEYSTORE_PATH")

android {
    namespace = "com.ercris.animemusic"
    compileSdk = 35
    defaultConfig {
        // Nuevo identificador: Android instalará esta edición como una app independiente.
        applicationId = "com.ercris.animemusic.next"
        minSdk = 23
        targetSdk = 35
        versionCode = 62
        versionName = "0.62-beta"
    }
    signingConfigs {
        if (!stableKeystorePath.isNullOrBlank()) {
            create("stable") {
                storeFile = file(stableKeystorePath)
                storePassword = System.getenv("ANIMEMUSIC_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANIMEMUSIC_KEY_ALIAS")
                keyPassword = System.getenv("ANIMEMUSIC_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        getByName("debug") {
            // Si se configura la keystore persistente en GitHub Secrets, todos los APK
            // debug se firman con la misma clave y Android permite actualizarlos.
            if (!stableKeystorePath.isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("stable")
            }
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
