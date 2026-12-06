import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val syncUrl = (localProps.getProperty("sync.url") ?: "").replace("\"", "\\\"")

android {
    namespace = "app.offlinemedia"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.offlinemedia"
        minSdk = 26
        targetSdk = 35
        versionCode = 9
        versionName = "1.8"
        buildConfigField("String", "SYNC_URL", "\"$syncUrl\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.02.00"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")

    // Media3 / ExoPlayer + Background MediaSession
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")
    implementation("com.google.guava:guava:33.3.1-android")

    // Fast local image thumbnails
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Lightweight QR code encoder for Wi-Fi casting
    implementation("com.google.zxing:core:3.5.3")
}
