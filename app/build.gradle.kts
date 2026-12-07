plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.patreek.drivedash"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.patreek.drivedash"
        minSdk = 21
        targetSdk = 35
        // In CI (.github/workflows/release.yml) arrivano dal tag e dal numero di commit, così
        // ogni release ha un versionCode crescente senza doverlo ricordare a mano. In locale
        // restano i default: una build locale risulta sempre "più vecchia" di qualunque release.
        versionCode = (findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = (findProperty("versionName") as String?) ?: "0.1.0"
    }

    // Chiave di firma delle release: vive SOLO nei secrets del repo GitHub (vedi
    // .github/workflows/release.yml) — mai nel repo, mai legata a un PC. Deve restare SEMPRE
    // la stessa: Android rifiuta un aggiornamento firmato con una chiave diversa
    // (INSTALL_FAILED_UPDATE_INCOMPATIBLE) e l'auto-aggiornamento smetterebbe di funzionare.
    val releaseKeystore = System.getenv("RELEASE_KEYSTORE_FILE")
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
            }
        }
    }

    sourceSets {
        getByName("main") {
            java.srcDirs("src/main/kotlin")
        }
        // Codice solo per la build di sviluppo (es. sonda ELM): mai incluso nella release.
        getByName("debug") {
            java.srcDirs("src/debug/kotlin")
        }
        getByName("test") {
            java.srcDirs("src/test/kotlin")
        }
        getByName("testDebug") {
            java.srcDirs("src/testDebug/kotlin")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (releaseKeystore != null) signingConfig = signingConfigs.getByName("release")
        }
        debug {
            isMinifyEnabled = false
            // Pacchetto separato: la build di sviluppo si installa accanto alla release (firmata
            // con un'altra chiave) senza conflitti e senza toccarne dati/impostazioni.
            applicationIdSuffix = ".debug"
        }
    }

    buildFeatures {
        viewBinding = true
        compose = false
        // BuildConfig.DEBUG: nomi via di esempio sull'HUD solo nella build di sviluppo.
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources.excludes.add("META-INF/*")
    }

    // APK separati per architettura CPU: l'APK "universale" con tutte e 4 le librerie
    // native della mappa supera i 30MB (limite di invio file in questa sessione) — split
    // per ABI genera file molto più piccoli, utili anche per installazione diretta più
    // rapida su head unit con storage/banda limitati.
    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
            isUniversalApk = true
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.viewpager2:viewpager2:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Persistenza griglia CarPlay (configurazione slot)
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // Mappa vettoriale 3D (edifici in prospettiva, stile Android Auto) per la home
    // Android Auto-style. Stile gratuito "liberty" di OpenFreeMap (nessuna API key),
    // supporta offline via OfflineManager. Sostituisce osmdroid (solo raster 2D).
    // Fermi alla 10.3.x: dalla 11.0 MapLibre richiede OpenGL ES 3.0, ma il head unit
    // (Mali-450 MP) ha solo ES 2.0 -> eglChooseConfig fallisce e la mappa resta bianca.
    implementation("org.maplibre.gl:android-sdk:10.3.7")
    // Già dipendenza runtime di MapLibre, dichiarata per poter passare un client con timeout e
    // parallelismo adatti al Wi-Fi lento del head unit (vedi MapTileCacheManager).
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
