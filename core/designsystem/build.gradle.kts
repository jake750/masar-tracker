plugins {
    id("masar.android.compose")
}
android { namespace = "com.fourat.masar.core.designsystem" }
dependencies {
    api(project(":core:model"))
    implementation(libs.androidx.core.ktx)
}
