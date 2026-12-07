// AGP 9 compiles Kotlin itself ("built-in Kotlin"); the Kotlin Gradle plugin on the classpath
// only pins the compiler version, which must match the Compose compiler plugin below.
buildscript {
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
    }
}

plugins {
    id("com.android.application") version "9.0.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
