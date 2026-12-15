// XToolbox 根构建脚本
// 环境要求：JDK 17+ / Android Studio Ladybug+ / compileSdk 35
// AGP 8.10.0：与内置 ShizukuX-API 复合构建（要求 8.10+）保持一致
plugins {
    id("com.android.application") version "8.10.0" apply false
    id("org.jetbrains.kotlin.android") version "2.0.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.20" apply false
}
