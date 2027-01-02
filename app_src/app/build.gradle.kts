import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 서명 키와 비밀번호는 소스 밖(../keystore)에 두고, 없으면 서명하지 않는다
val keyDir = rootProject.file("../keystore")
val keyInfo = Properties().apply {
    val file = keyDir.resolve("keystore.properties")
    if (file.exists()) file.inputStream().use(::load)
}

android {
    namespace = "com.okson.ytdownloader"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.okson.ytdownloader"
        minSdk = 31 // Android 12 이상
        targetSdk = 36
        versionCode = (findProperty("appVersionCode") as String?)?.toInt() ?: 11
        versionName = findProperty("appVersionName") as String? ?: "1.0.0"
        ndk { abiFilters += "arm64-v8a" } // 갤럭시 S26 Ultra(64비트 ARM)
    }
    signingConfigs {
        if (keyInfo.isNotEmpty()) {
            create("release") {
                storeFile = keyDir.resolve(keyInfo.getProperty("storeFile"))
                keyAlias = keyInfo.getProperty("keyAlias")
                storePassword = keyInfo.getProperty("password")
                keyPassword = keyInfo.getProperty("password")
            }
        }
    }
    buildTypes {
        release { signingConfig = signingConfigs.findByName("release") }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // youtubedl-android는 실행 파일을 .so로 풀어서 실행하므로 압축 해제 설치가 필요함
    packaging { jniLibs { useLegacyPackaging = true } }
}

dependencies {
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")
    implementation(platform("androidx.compose:compose-bom:2026.03.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1")
    testImplementation("junit:junit:4.13.2")
}
