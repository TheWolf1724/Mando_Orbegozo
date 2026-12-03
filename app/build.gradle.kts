// Mando Orbegozo — Autor: TheWolf1724
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.thewolf1724.mandoorbegozo"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.thewolf1724.mandoorbegozo"
        minSdk = 26
        targetSdk = 35
        // En cada publicación suben los dos: versionCode (+1) y versionName (X.Y.Z, igual que la etiqueta vX.Y.Z).
        versionCode = 1
        versionName = "1.0.0"
    }

    // La clave de firma vive fuera del repositorio, en ~/.mandoorbegozo/. Sin ella, el release queda sin firmar.
    val firmaLocal = File(System.getProperty("user.home"), ".mandoorbegozo/keystore.properties")
    if (firmaLocal.isFile) {
        val props = Properties().apply { firmaLocal.inputStream().use { load(it) } }
        signingConfigs {
            create("release") {
                storeFile = file(props.getProperty("storeFile"))
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            signingConfigs.findByName("release")?.let { signingConfig = it }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")

    testImplementation("junit:junit:4.13.2")
    // En las pruebas de JVM, org.json de Android es un esqueleto: se usa la implementación real.
    testImplementation("org.json:json:20250517")
}
