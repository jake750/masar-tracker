import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// Signing: CI passes the keystore through env vars; locally a keystore.properties may exist.
val keystoreProps = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun signingValue(env: String, prop: String): String? = System.getenv(env) ?: keystoreProps.getProperty(prop)

android {
    namespace = "com.fourat.masar.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.fourat.masar"
        minSdk = 26
        targetSdk = 36
        versionCode = providers.gradleProperty("masar.versionCode").get().toInt()
        versionName = providers.gradleProperty("masar.versionName").get()
        testInstrumentationRunner = "com.fourat.masar.app.HiltTestRunner"
    }

    signingConfigs {
        create("release") {
            val path = signingValue("MASAR_KEYSTORE_PATH", "storeFile")
            if (path != null) {
                storeFile = file(path)
                storePassword = signingValue("MASAR_KEYSTORE_PASSWORD", "storePassword")
                keyAlias = signingValue("MASAR_KEY_ALIAS", "keyAlias")
                keyPassword = signingValue("MASAR_KEY_PASSWORD", "keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            val release = signingConfigs.getByName("release")
            signingConfig = if (release.storeFile != null) release else signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    androidResources {
        generateLocaleConfig = true
        // The libraries bring texts in about 80 languages; Masar speaks two.
        localeFilters += listOf("en", "ar")
    }
    // Play would send an English phone the English texts only, and the language switch in Settings
    // would then have no Arabic to switch to.
    bundle { language { enableSplit = false } }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    testOptions { unitTests.isIncludeAndroidResources = true }
    // MapLibre's native code is most of a 54 MB universal APK. Release APKs for testers are
    // split per CPU plus one universal APK for emulators and anyone unsure;
    // the Play Store gets the AAB, which splits by itself. Debug builds stay one APK.
    splits {
        abi {
            isEnable = gradle.startParameter.taskNames.any { it.contains("assemble", ignoreCase = true) && it.contains("release", ignoreCase = true) }
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }
    lint {
        // Lints every module the app depends on; issues that predate CI live in the baseline,
        // new errors fail the build.
        checkDependencies = true
        abortOnError = true
        warningsAsErrors = false
        checkReleaseBuilds = false
        baseline = file("lint-baseline.xml")
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:tracking"))
    implementation(project(":core:data"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:map"))
    implementation(project(":feature:onboarding"))
    implementation(project(":feature:record"))
    implementation(project(":feature:activities"))
    implementation(project(":feature:progress"))
    implementation(project(":feature:challenges"))
    implementation(project(":feature:settings"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons.extended)
    implementation(libs.compose.animation)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.splashscreen)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.hilt.work)
    implementation(libs.work.runtime)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.glance.appwidget)
    implementation(libs.glance.material3)
    implementation(libs.play.wearable)
    implementation(libs.coroutines.play.services)
    implementation(libs.serialization.json)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.hilt.android.testing)
    kspAndroidTest(libs.hilt.compiler)
    debugImplementation(libs.compose.ui.test.manifest)
}
