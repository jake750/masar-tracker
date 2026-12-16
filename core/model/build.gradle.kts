plugins {
    id("masar.jvm.library")
    alias(libs.plugins.kotlin.serialization)
}
dependencies {
    api(libs.serialization.json)
}
