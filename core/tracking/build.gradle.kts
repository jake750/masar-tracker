plugins {
    id("masar.jvm.library")
    alias(libs.plugins.kotlin.serialization)
}
dependencies {
    api(project(":core:model"))
}
