# Shizuku API（ShizukuX Drop-In 同包名兼容）
-keep class moe.shizuku.** { *; }
-dontwarn moe.shizuku.**

# libsu
-keep class com.topjohnwu.superuser.** { *; }
-dontwarn com.topjohnwu.superuser.**

# 本应用混淆基础
-keepattributes SourceFile,LineNumberTable
