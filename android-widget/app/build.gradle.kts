plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "io.github.metapbl.shiftwidget"
    compileSdk = 34

    defaultConfig {
        applicationId = "io.github.metapbl.shiftwidget"
        minSdk = 26
        targetSdk = 34
        versionCode = 10
        versionName = "1.0.9"
    }

    buildTypes {
        getByName("debug") {
            isMinifyEnabled = false
        }
        getByName("release") {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
}
