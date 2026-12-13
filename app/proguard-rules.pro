# Xposed module entry point and SystemUI hooks
-keep class de.robv.android.xposed.** { *; }
-dontwarn de.robv.android.xposed.**
-keep class * implements de.robv.android.xposed.IXposedHookLoadPackage { *; }
-keep class com.sweet.nowbar.xposed.** { *; }
-keep class com.sweet.nowbar.data.NowBarActions { *; }
-keep class com.sweet.nowbar.data.NowBarCard { *; }
-keep class com.sweet.nowbar.data.NowBarCard$** { *; }
