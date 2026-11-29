plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.personal.mimusica"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.personal.mimusica"
        minSdk = 26
        targetSdk = 35
        // GitHub Actions pone estos valores en cada versión publicada
        versionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("VERSION_NAME") ?: "1.0"
        buildConfigField("String", "UPDATE_REPO", "\"${System.getenv("UPDATE_REPO") ?: ""}\"")
    }
    // Firma permanente: todas las versiones deben firmarse con la MISMA llave
    // para que Android acepte instalarlas encima. Guarda firma/mimusica.keystore en un lugar seguro.
    signingConfigs {
        create("mimusica") {
            storeFile = file(System.getenv("KEYSTORE_FILE") ?: "../firma/mimusica.keystore")
            storePassword = System.getenv("KEYSTORE_PASSWORD") ?: "android"
            keyAlias = System.getenv("KEY_ALIAS") ?: "androiddebugkey"
            keyPassword = System.getenv("KEY_PASSWORD") ?: "android"
        }
    }
    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("mimusica")
        }
        release {
            // Versión optimizada: código reducido y compilado para ir fluido
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("mimusica")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.media:media:1.7.0")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    // SDK oficial de Spotify para controlar su app (App Remote 0.8.0, de github.com/spotify/android-sdk)
    implementation(files("libs/spotify-app-remote-release-0.8.0.aar"))
    implementation("com.google.code.gson:gson:2.11.0")
    // Inicio de sesión con Google (solo lectura de YouTube) para "Me gusta" y playlists
    implementation("com.google.android.gms:play-services-auth:21.5.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-gif:2.7.0") // GIF animado de fondo
    // Quitar el fondo de tu GIF de avatar con IA (en el teléfono, sin internet después de la 1ª vez)
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")

}
