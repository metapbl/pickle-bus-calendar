import java.io.File

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// ── 고정 서명 키(선택) ────────────────────────────────────────────────
// KEYSTORE_PATH · KEYSTORE_PASS · KEY_ALIAS · KEY_PASS 네 환경변수가 모두 채워져 있고
// KEYSTORE_PATH 파일이 실제로 있을 때만 그 키스토어로 서명합니다.
// 하나라도 비어 있으면(Secret 미등록, 포크 빌드 등) 기존 Android 기본 debug 키로 그대로 빌드됩니다.
// KEYSTORE_PATH 상대 경로는 android-widget/ 기준입니다. (예: app/release-key.jks)
val fixedKeystorePath: String? = System.getenv("KEYSTORE_PATH")?.trim()?.takeIf { it.isNotEmpty() }
val fixedKeystorePass: String? = System.getenv("KEYSTORE_PASS")?.takeIf { it.isNotEmpty() }
val fixedKeyAlias: String? = System.getenv("KEY_ALIAS")?.trim()?.takeIf { it.isNotEmpty() }
val fixedKeyPass: String? = System.getenv("KEY_PASS")?.takeIf { it.isNotEmpty() }

val fixedKeystoreFile: File? = fixedKeystorePath?.let { rootProject.file(it) }

val hasFixedSigning: Boolean =
    fixedKeystoreFile != null && fixedKeystoreFile.exists() &&
        fixedKeystorePass != null && fixedKeyAlias != null && fixedKeyPass != null

android {
    namespace = "io.github.metapbl.shiftwidget"
    compileSdk = 34

    defaultConfig {
        applicationId = "io.github.metapbl.shiftwidget"
        minSdk = 26
        targetSdk = 34
        versionCode = 31
        versionName = "1.3.2"
    }

    signingConfigs {
        if (hasFixedSigning) {
            create("fixed") {
                storeFile = fixedKeystoreFile
                storePassword = fixedKeystorePass
                keyAlias = fixedKeyAlias
                keyPassword = fixedKeyPass
            }
        }
    }

    buildTypes {
        getByName("debug") {
            isMinifyEnabled = false
            // 고정 키가 준비된 경우에만 교체 — 없으면 AGP 기본 debug 키가 그대로 쓰입니다.
            if (hasFixedSigning) {
                signingConfig = signingConfigs.getByName("fixed")
            }
        }
        // 배포하는 빌드. 키가 없는 포크에서도 설치할 수 있는 APK가 나오게 기본 debug 키로 서명한다.
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (hasFixedSigning) "fixed" else "debug")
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

if (hasFixedSigning) {
    logger.lifecycle("서명: 고정 키스토어 ${fixedKeystoreFile?.name} (alias ${fixedKeyAlias}) 사용")
} else {
    logger.lifecycle("서명: Android 기본 debug 키스토어 사용 (고정 서명 환경변수 4개가 모두 설정되지 않음)")
}

dependencies {
    // 위젯 자동 새로고침(v1.2.5). 2.10 부터는 compileSdk 35 가 필요하다.
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    testImplementation("junit:junit:4.13.2")
}
