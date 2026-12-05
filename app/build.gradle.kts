plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.fytcan.radiocheck"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.fytcan.radiocheck"
        minSdk = 29          // Android 10 (FYT UIS7862 trở lên)
        targetSdk = 34
        // CI truyền -PciBuild=<số lần chạy> để versionCode luôn tăng (cần cho tự cập nhật).
        val ciBuild = (project.findProperty("ciBuild") as String?)?.toIntOrNull()
        versionCode = if (ciBuild != null) 1000 + ciBuild else 1
        versionName = "0.1.0" + (ciBuild?.let { "-b$it" } ?: "")
        // Repo công khai: app tải version.json + APK từ release "latest" của chính repo này.
        val updateBase = (project.findProperty("updateBase") as String?)
            ?: "https://github.com/hungpqz/fyt-radio-test/releases/download/latest/"
        buildConfigField("String", "UPDATE_BASE", "\"$updateBase\"")
    }

    // Khóa debug cố định trong repo: bản build nào cũng cùng chữ ký, cài đè được.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug { signingConfig = signingConfigs.getByName("debug") }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core"))

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)

    testImplementation(libs.junit)
}
