-dontobfuscate

-keep class com.kadirjeager.pixelunbound.** { *; }

-dontwarn de.robv.android.xposed.**
-dontwarn javax.naming.**

-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
