# LSPosed loads the entry class by name and calls into it from other processes.
-keep class com.hypereffects.app.xposed.** { *; }
-keep class com.hypereffects.app.core.ModuleStatus { *; }
-dontwarn de.robv.android.xposed.**
-keepattributes SourceFile,LineNumberTable
-dontwarn javax.annotation.**
