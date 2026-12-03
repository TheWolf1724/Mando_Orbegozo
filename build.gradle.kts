// Mando Orbegozo — Autor: TheWolf1724
plugins {
    id("com.android.application") version "9.5.0" apply false
    // Fija el plugin de Kotlin en 2.4.21 (AGP 9 trae Kotlin integrado con una versión mínima menor).
    id("org.jetbrains.kotlin.jvm") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
