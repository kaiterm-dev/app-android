plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.jetbrains.kotlin.plugin.serialization)
}

android {
    namespace = "dev.kaiterm.kaiterm"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    val screenshotBuild = providers.gradleProperty("kaiterm.screenshotBuild").orNull == "true"

    defaultConfig {
        applicationId = "dev.kaiterm.kaiterm"
        minSdk = 28
        targetSdk = 37
        // Release builds pass the version; versionCode must grow for APK updates to install over the old one.
        val appVersion = providers.gradleProperty("appVersion").getOrElse("5.0.0")
        val (major, minor, patch) = appVersion.split('.').map { it.toInt() }
        versionCode = major * 10000 + minor * 100 + patch
        versionName = appVersion

        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "SCREENSHOT_BUILD", screenshotBuild.toString())
        }
        release {
            buildConfigField("boolean", "SCREENSHOT_BUILD", "false")
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        // Prefer the NDK 28 build from :native:ssh2 over Termux's 4 KB-aligned copy.
        jniLibs.pickFirsts += "**/libtermux.so"
    }
    lint {
        // Lint analyzes the superseded AAR copy; final APK alignment is verified in the build checks.
        disable += "Aligned16KB"
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.termux.terminal.view)
    implementation(libs.termux.terminal.emulator)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.core)
    implementation(libs.kotlinx.serialization.json)
    testImplementation("junit:junit:4.13.2")
    debugImplementation(libs.androidx.compose.ui.tooling)
}
