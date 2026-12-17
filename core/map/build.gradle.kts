plugins {
    id("masar.android.compose")
}
android { namespace = "com.fourat.masar.core.map" }
dependencies {
    api(project(":core:model"))
    implementation(project(":core:tracking"))
    implementation(project(":core:designsystem"))
    api(libs.maplibre)
    implementation(libs.androidx.lifecycle.runtime.compose)
}
