plugins {
    id("masar.android.feature")
}
android { namespace = "com.fourat.masar.feature.settings" }
dependencies {
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
}
