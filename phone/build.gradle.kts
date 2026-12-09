plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// FaouziTV Téléphone : films, séries et direct sur le téléphone + télécommande de la Fire TV (ADB par le Wi-Fi).
// Le code des données (abonnement Xtream, catalogue, accueil façon Netflix) est celui de l'app TV, lu tel quel
// dans app/src/main : la version TV n'est pas modifiée.
val buildNumber = (project.findProperty("versionCode") as String?)?.toIntOrNull() ?: 1
val shared = "../app/src/main/java/com/faouzi/tv"

android {
    // Même espace de noms que l'app TV : le code partagé utilise com.faouzi.tv.BuildConfig et com.faouzi.tv.FaouziApp
    namespace = "com.faouzi.tv"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.faouzi.tv.phone"
        minSdk = 26
        targetSdk = 34
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
        val repo = System.getenv("GITHUB_REPOSITORY")?.takeIf { it.isNotBlank() } ?: "nord159/FaouziTV"
        buildConfigField("String", "UPDATE_REPO", "\"$repo\"")
    }

    sourceSets {
        getByName("main") {
            java.srcDirs("src/main/java", "$shared/data", "$shared/util")
            assets.srcDirs("../app/src/main/assets")
        }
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
            // Pas de R8 : plus sûr (le Direct TV avait planté avec R8), l'APK est juste un peu plus gros
            isMinifyEnabled = false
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
    packaging {
        resources.excludes += setOf("META-INF/*.kotlin_module", "META-INF/versions/**")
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
    implementation("org.jellyfin.media3:media3-ffmpeg-decoder:1.5.0+1")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // Utilisé par util/PhoneForm.kt (QR code de l'app TV), compilé avec le code partagé
    implementation("com.google.zxing:core:3.5.3")

    // Télécommande : client ADB en Kotlin (sans serveur adb), pour piloter la Fire TV par le Wi-Fi
    implementation("dev.mobile:dadb:1.2.10")
}
