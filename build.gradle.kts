// Top-level build script.
// AGP 9.5.3 has built-in Kotlin (default KGP 2.2.10). KSP 2.3.15 requires
// KGP 2.3.20+, so pin KGP explicitly and align the Compose compiler plugin
// to the same version in gradle/libs.versions.toml.
buildscript {
    dependencies {
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}
