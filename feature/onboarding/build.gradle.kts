plugins {
    id("masar.android.feature")
}
android { namespace = "com.fourat.masar.feature.onboarding" }
dependencies {
    implementation(project(":core:tracking"))
    implementation(project(":core:map"))
}
