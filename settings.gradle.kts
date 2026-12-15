pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
    }
}

rootProject.name = "XToolbox"
include(":app")

// ==== ShizukuX-API 源码子模块（内置，裁剪自 qianyumeng0228/ShizukuX-API，MIT）====
// 提供 ShizukuXAPI 扩展（executeShell / Settings / Dhizuku / Plus 服务），
// 依赖坐标 xyz.shizuku.extra:api:13.1.0-plus，经复合构建替换为仓库内源码 deps/shizukux-api。
//
// 路径解析优先级：
//   1. local.properties 的 shizukuXApiPath（本机覆盖，不进版本库）
//   2. -PshizukuXApiPath=... 命令行覆盖
//   3. 默认 deps/shizukux-api（仓库自带，clone 即可编译）
//
// 注意：外部 aidl.exe 在含中文的路径下写出的依赖文件会破坏 UTF-8 解析，
// 因此若工程位于中文路径，请把 local.properties 的 shizukuXApiPath
// 指向一个纯 ASCII 副本（例如 F:/xtoolbox-deps/shizukux-api）。
val localProps = java.util.Properties().apply {
    val f = file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

val shizukuXApiPath: String = localProps.getProperty("shizukuXApiPath")
    ?: providers.gradleProperty("shizukuXApiPath").getOrElse("deps/shizukux-api")

includeBuild(shizukuXApiPath)
