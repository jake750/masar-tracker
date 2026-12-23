plugins {
    id("masar.android.compose")
}
android { namespace = "com.fourat.masar.core.designsystem" }
dependencies {
    api(project(":core:model"))
    implementation(libs.androidx.core.ktx)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.robolectric)
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
