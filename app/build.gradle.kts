plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val vCode = (project.findProperty("versionCode") as String?)?.toInt() ?: 1
val vName = (project.findProperty("versionName") as String?) ?: "1.0.0"

android {
    namespace = "tw.rcj811.yunweather"
    compileSdk = 35
    defaultConfig {
        applicationId = "tw.rcj811.yuntianqi"
        minSdk = 26
        targetSdk = 35
        versionCode = vCode
        versionName = vName
    }
    // 簽名鑰匙：CI 用秘密設定 KEYSTORE_PASS 解開加密的 yun-release.jks.enc；沒有時退回除錯簽名
    val ksFile = System.getenv("KEYSTORE_FILE")?.let { file(it) }
    val ksPass = System.getenv("KEYSTORE_PASS")
    signingConfigs {
        if (ksFile != null && ksFile.exists() && !ksPass.isNullOrEmpty()) {
            create("release") {
                storeFile = ksFile
                storePassword = ksPass
                keyAlias = "yun"
                keyPassword = ksPass
                // sign with every scheme so older / customised installers (some phone brands) accept it
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    lint { abortOnError = false; checkReleaseBuilds = false }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(bom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
