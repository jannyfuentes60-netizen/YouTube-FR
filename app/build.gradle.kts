plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    // Mismo paquete que la 0.1.0 Flutter: instala ENCIMA sin perder
    // la sesión guardada. Distinto del de Music
    // (djfaraon.pocoyitube.music) para que coexistan.
    namespace = "djfaraon.pocoyitube"
    compileSdk = 36

    defaultConfig {
        applicationId = "djfaraon.pocoyitube"
        minSdk = 24
        targetSdk = 36
        // 0.1.0 Flutter era 2001 (arm64). 0.2.0 Kotlin: 2002.
        // 0.2.1: lens fuera en MediaTek (no bastó, siguió cerrando
        // sin crash log). 0.2.2: arranque seguro sin backdrop en
        // MediaTek/Mali + breadcrumb de arranque en Descargas.
        versionCode = 2004
        versionName = "0.2.2"
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }

    signingConfigs {
        // La firma fija (72:6B:…:90:42) NO vive en el repo: en CI
        // el APK sale con la firma debug del runner y se re-firma
        // en local antes de entregar. Si POCOYI_KEYSTORE apunta a
        // un keystore local, se usa ese.
        val keystorePath = System.getenv("POCOYI_KEYSTORE")
        if (!keystorePath.isNullOrBlank() && file(keystorePath).exists()) {
            create("fixed") {
                storeFile = file(keystorePath)
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        release {
            // R8 apagado por ahora, igual que Music: sin reglas de
            // keep verificadas puede romper librerías en silencio.
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.findByName("fixed")
                ?: signingConfigs.getByName("debug")
        }
        debug {
            signingConfigs.findByName("fixed")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
    buildFeatures {
        compose = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")

    // Compose 1.10.3: la línea contra la que compila Backdrop
    // 1.0.6 (liquid glass de Kyant0, el motor de BitChord/Mornye).
    implementation("androidx.compose.ui:ui:1.10.3")
    implementation("androidx.compose.ui:ui-graphics:1.10.3")
    implementation("androidx.compose.foundation:foundation:1.10.3")
    implementation("androidx.compose.material3:material3:1.4.0")
    // Liquid glass REAL (refracción + blur + highlight), Apache-2.0,
    // Maven Central. Verificado 2026-12-17: POM 200.
    implementation("io.github.kyant0:backdrop:1.0.6")

    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // Reproductor + sesión multimedia (segundo plano/PiP).
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")
    implementation("androidx.media3:media3-datasource:1.5.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
}
