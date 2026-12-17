plugins {
    id("masar.android.feature")
}
android { namespace = "com.fourat.masar.feature.progress" }
dependencies {
    implementation(project(":core:tracking"))
    implementation(project(":core:map"))
    implementation(project(":feature:activities"))
}
