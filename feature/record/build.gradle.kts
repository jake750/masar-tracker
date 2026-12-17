plugins {
    id("masar.android.feature")
}
android { namespace = "com.fourat.masar.feature.record" }
dependencies {
    implementation(project(":core:tracking"))
    implementation(project(":core:map"))
    implementation(libs.play.location)
    implementation(libs.coroutines.play.services)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.core.ktx)
    implementation(libs.work.runtime)
}
