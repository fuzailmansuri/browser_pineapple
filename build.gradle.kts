plugins {
    id("com.android.application") version "9.5.3" apply false
    kotlin("jvm") version "2.4.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.20" apply false
}

providers.gradleProperty("native").orNull.let { require(it in setOf(null, "rust", "blood")) { "-Pnative is rust or blood, not $it" } }
