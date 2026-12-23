plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Broj builda s GitHub Actionsa -> svaka nova verzija ima veći versionCode,
// pa se APK može instalirati preko stare verzije bez brisanja podataka.
val buildNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1

android {
    namespace = "hr.thestala.jukebox"
    compileSdk = 35

    defaultConfig {
        applicationId = "hr.thestala.jukebox"
        minSdk = 24
        targetSdk = 35
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
    }

    // Stalni ključ za potpis (na GitHubu, vidi .github/workflows/build.yml): svaka nova
    // verzija se instalira preko stare. Bez njega (lokalni build) potpisuje se debug ključem.
    val jukeboxKey = System.getenv("JUKEBOX_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (jukeboxKey != null) {
            create("jukebox") {
                storeFile = jukeboxKey
                storeType = "pkcs12"
                storePassword = System.getenv("JUKEBOX_KEY_PASSWORD")
                keyAlias = "jukebox"
                keyPassword = System.getenv("JUKEBOX_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // "release" je važan jer je Compose u debug buildu znatno sporiji.
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (jukeboxKey != null) "jukebox" else "debug")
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
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
    // zajednički kod s aplikacijom za tablet (protokol, karaoke tekst)
    sourceSets.getByName("main").java.srcDir(rootProject.file("shared/src"))
    // u JVM testovima android.util.Log i sl. ne rade ništa (umjesto iznimke)
    testOptions.unitTests.isReturnDefaultValues = true
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")

    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.5.1")

    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    testImplementation("junit:junit:4.13.2")
}
