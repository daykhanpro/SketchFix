plugins {
    id("com.android.application") version "8.9.1"
    id("org.jetbrains.kotlin.android") version "2.1.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.0"
}

kotlin { jvmToolchain(17) }

android {
    namespace = "com.sketchfix.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.sketchfix.app"
        minSdk = 29
        targetSdk = 36
        versionCode = 5
        versionName = "1.4"
        ndk { abiFilters += "arm64-v8a" }
    }

    sourceSets["main"].apply {
        manifest.srcFile("src/AndroidManifest.xml")
        java.srcDirs("src")
        assets.srcDirs("assets")
    }

    signingConfigs {
        create("release") {
            storeFile = file("release.jks")
            storePassword = "android123"
            keyAlias = "key"
            keyPassword = "android123"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
    }

    androidResources { localeFilters += "en" }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.02.00"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("org.tensorflow:tensorflow-lite:2.16.1")
}
