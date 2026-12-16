plugins {
    id("masar.android.library")
    id("masar.android.hilt")
    alias(libs.plugins.room)
    alias(libs.plugins.kotlin.serialization)
}
android {
    namespace = "com.fourat.masar.core.data"
    defaultConfig { minSdk = 26 }
}
room { schemaDirectory("$projectDir/schemas") }
dependencies {
    api(project(":core:model"))
    api(project(":core:tracking"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    api(libs.datastore.preferences)
    api(libs.health.connect)
    implementation(libs.work.runtime)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.coroutines.android)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.room.testing)
}
