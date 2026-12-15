plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.xtoolbox.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.xtoolbox.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.03")
    implementation(composeBom)

    // Compose / Material3
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // AndroidX
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.6")
    implementation("androidx.navigation:navigation-compose:2.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // 四档权限底座
    // rikka.shizuku.Shizuku 由内置的 ShizukuX-API 源码子模块提供（13.1.0-plus，超集：
    // 保留 newProcess 公开进程 API + isCustomApiEnabled/Dhizuku/Plus 服务）。
    // provider 仍用官方 12.2.0（仅做 binder 初始化转发，与 ShizukuX 服务端兼容）；
    // 排除其传递的旧 api/aidl/shared（由本地 ShizukuX-API 模块替代，避免重复类）。
    implementation("dev.rikka.shizuku:provider:12.2.0") {
        exclude(group = "dev.rikka.shizuku", module = "api")
        exclude(group = "dev.rikka.shizuku", module = "aidl")
        exclude(group = "dev.rikka.shizuku", module = "shared")
    }
    implementation("com.github.topjohnwu.libsu:core:5.2.2")

    // ShizukuX 增强 API（源码子模块，复合构建；已替代 dev.rikka.shizuku:api）
    implementation("xyz.shizuku.extra:api:13.1.0-plus")
}
