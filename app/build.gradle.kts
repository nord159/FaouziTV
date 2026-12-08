plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val buildNumber = (project.findProperty("versionCode") as String?)?.toIntOrNull() ?: 1

android {
    namespace = "com.faouzi.tv"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.faouzi.tv"
        minSdk = 22
        targetSdk = 34
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
        // Dépôt GitHub de l'app (mises à jour, Top 10, signalement de plantage) : celui qui compile, donc une copie
        // (fork) du projet pointe automatiquement vers son propre dépôt. Hors GitHub Actions : dépôt d'origine.
        val repo = System.getenv("GITHUB_REPOSITORY")?.takeIf { it.isNotBlank() } ?: "faouzibabylone/faouzitv"
        buildConfigField("String", "UPDATE_REPO", "\"$repo\"")
    }

    val storePath = System.getenv("SIGNING_STORE_FILE")
    val hasReleaseKey = storePath != null && file(storePath).exists()

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = file(storePath!!)
                storePassword = System.getenv("SIGNING_STORE_PASSWORD")
                keyAlias = System.getenv("SIGNING_KEY_ALIAS")
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // R8 : Compose bien plus fluide. Règles prudentes dans proguard-rules.pro (Media3 gardé en entier).
            // -Pminify=false le coupe (comparaison sur émulateur).
            isMinifyEnabled = (project.findProperty("minify") as String?)?.toBoolean() ?: true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (hasReleaseKey) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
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
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")

    val media3 = "1.5.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    // Décodeur logiciel FFmpeg (DTS, TrueHD… que la Fire TV ne décode pas) — paquet précompilé de Jellyfin
    implementation("org.jellyfin.media3:media3-ffmpeg-decoder:1.5.0+1")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.google.zxing:core:3.5.3")
    // Rangée « À suivre » de l'écran d'accueil Google TV / Android TV
    implementation("androidx.tvprovider:tvprovider:1.0.0")

    testImplementation("junit:junit:4.13.2")
    // Vrai org.json pour les tests (celui d'Android est vide hors de l'appareil)
    testImplementation("org.json:json:20240303")
    // Robolectric : JsonReader, Base64, SharedPreferences d'Android dans les tests (parsing Xtream, catalogue)
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}
