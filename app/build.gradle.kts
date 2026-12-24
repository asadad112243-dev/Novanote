import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

val novaAbis = (providers.gradleProperty("novaAbis").orNull ?: "arm64-v8a").split(",").map { it.trim() }

android {
    namespace = "com.novanote.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.novanote.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        ndk { abiFilters += novaAbis }
    }

    buildTypes {
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    packaging {
        // The ggml CPU backends are plugins found by file path in nativeLibraryDir
        // (GGML_BACKEND_DL=ON). With the default (extractNativeLibs=false) the .so files stay
        // inside the APK, that folder is empty and llama.cpp reports "no backends are loaded".
        jniLibs { useLegacyPackaging = true }
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons.extended)
    implementation(libs.activity.compose)
    implementation(libs.navigation.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.coroutines.android)
    implementation(libs.pdfbox.android)
    implementation(project(":llama"))
    testImplementation(libs.junit)
    testImplementation(libs.orgjson)
    debugImplementation(libs.compose.ui.tooling)
}
