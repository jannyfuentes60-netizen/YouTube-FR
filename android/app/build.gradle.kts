plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("dev.flutter.flutter-gradle-plugin")
}

android {
    // PocoyiTUBE general: paquete DISTINTO del de Music
    // (djfaraon.pocoyitube.music) para que coexistan en el teléfono.
    namespace = "djfaraon.pocoyitube"
    // compileSdk 37 FIJO: lo exige InnerTubeX 0.14.0 (igual que
    // Music; el workflow instala platforms;android-37.0).
    compileSdk = (findProperty("pocoyiCompileSdk") as String?)?.toInt() ?: 37
    ndkVersion = flutter.ndkVersion

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    defaultConfig {
        applicationId = "djfaraon.pocoyitube"
        minSdk = 24
        targetSdk = flutter.targetSdkVersion
        versionCode = flutter.versionCode
        versionName = flutter.versionName
    }

    signingConfigs {
        // FIRMA FIJA, el mismo keystore de siempre (SHA-256
        // 72:6B:…:90:42): el workflow decodifica el secreto
        // KEYSTORE_BASE64 en ~/.android/debug.keystore; en local
        // se puede apuntar POCOYI_KEYSTORE al archivo.
        val keystorePath = System.getenv("POCOYI_KEYSTORE")
            ?: "${System.getProperty("user.home")}/.android/debug.keystore"
        create("fixed") {
            storeFile = file(keystorePath)
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            val keystore = signingConfigs.getByName("fixed").storeFile
            if (keystore != null && keystore.exists()) {
                signingConfig = signingConfigs.getByName("fixed")
            }
        }
        release {
            // R8 apagado, igual que Music: sin reglas de keep puede
            // romper el init de librerías del motor.
            isMinifyEnabled = false
            isShrinkResources = false
            val keystore = signingConfigs.getByName("fixed").storeFile
            signingConfig = if (keystore != null && keystore.exists()) {
                signingConfigs.getByName("fixed")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

flutter {
    source = "../.."
}

dependencies {
    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.0")
    implementation("io.ktor:ktor-client-okhttp:3.6.0")
    implementation("io.ktor:ktor-client-content-negotiation:3.6.0")
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.6.0")
    // InnerTubeX v0.14.0, igual que BitChord y PocoyiTUBE Music.
    implementation("com.github.MetrolistGroup.innertubex:innertubex-android:v0.14.0")
    // Reproductor de video + sesión multimedia (segundo plano/PiP).
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")
    implementation("androidx.media3:media3-datasource:1.5.1")
}
