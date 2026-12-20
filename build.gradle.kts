// AGP 9 has Kotlin built in. The Kotlin plugin is declared (not applied) only to pin the Kotlin version,
// which must match the Compose compiler plugin.
plugins {
    id("com.android.application") version "9.4.1" apply false
    id("org.jetbrains.kotlin.android") version "2.5.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
}
