# Keep names readable in crash logs.
-dontobfuscate
-keep class org.mozilla.** { *; }
-dontwarn java.beans.**
-dontwarn javax.script.**
-dontwarn javax.annotation.**
-dontwarn org.yaml.snakeyaml.**
