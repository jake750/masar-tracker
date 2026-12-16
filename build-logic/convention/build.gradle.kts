plugins { `kotlin-dsl` }

group = "com.fourat.masar.buildlogic"

java { toolchain { languageVersion.set(JavaLanguageVersion.of(17)) } }

dependencies {
    compileOnly(libs.android.gradle.plugin)
    compileOnly(libs.kotlin.gradle.plugin)
    compileOnly(libs.compose.gradle.plugin)
    compileOnly(libs.ksp.gradle.plugin)
}

gradlePlugin {
    plugins {
        register("androidLibrary") { id = "masar.android.library"; implementationClass = "AndroidLibraryConventionPlugin" }
        register("androidCompose") { id = "masar.android.compose"; implementationClass = "AndroidComposeConventionPlugin" }
        register("androidFeature") { id = "masar.android.feature"; implementationClass = "AndroidFeatureConventionPlugin" }
        register("androidHilt") { id = "masar.android.hilt"; implementationClass = "AndroidHiltConventionPlugin" }
        register("jvmLibrary") { id = "masar.jvm.library"; implementationClass = "JvmLibraryConventionPlugin" }
    }
}
