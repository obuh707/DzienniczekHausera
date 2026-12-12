// Aplikacja na zegarek z Wear OS (np. Xiaomi Watch 2): test obracania dłoni.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "pl.hauser.dzienniczek.wear"
    compileSdk = 36

    defaultConfig {
        // Ten sam applicationId co w telefonie – wymóg Wearable Data Layer
        // (obie aplikacje muszą też być podpisane tym samym kluczem).
        applicationId = "pl.hauser.dzienniczek"
        minSdk = 30          // Wear OS 3+
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
    }

    // Wspólny klucz debug w repozytorium: telefon i zegarek muszą być podpisane tym samym kluczem
    // (Wearable Data Layer), a kolejne wersje z CI i z Android Studio instalują się jedna na drugiej.
    // To klucz WYŁĄCZNIE do wersji debug – nie używać do publikacji w Sklepie Play.
    signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("keystore/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":analysis"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.wear.compose.material)
    implementation(libs.androidx.wear.compose.foundation)
    implementation(libs.play.services.wearable)
    implementation(libs.kotlinx.coroutines.play.services)
}
