plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Every commit is a new version: the commit count is the versionCode, on this PC and on GitHub alike.
val commitCount = runCatching {
    providers.exec { commandLine("git", "rev-list", "--count", "HEAD") }.standardOutput.asText.get().trim().toInt()
}.getOrElse {
    logger.warn("git not available, building as version 1: this build will be offered an update")
    1
}
// Set only on GitHub; local builds use Android Studio's own debug key, which is the same key.
val ciKeystore: String? = System.getenv("DEBUG_KEYSTORE")

android {
    namespace = "dev.oukitelmon.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.oukitelmon.app"
        minSdk = 26
        targetSdk = 36
        versionCode = commitCount
        versionName = "0.4.$commitCount"
        buildConfigField("String", "UPDATE_REPO", "\"lobantsov/OukitelAPP\"")
    }

    signingConfigs {
        getByName("debug") {
            if (ciKeystore != null) storeFile = file(ciKeystore)
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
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
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":protocol"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.datastore.preferences)
    implementation(libs.core.ktx)
    debugImplementation(libs.compose.ui.tooling)
}
