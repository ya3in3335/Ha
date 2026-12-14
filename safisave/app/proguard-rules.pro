# youtubedl-android maps yt-dlp JSON with Jackson: keep its model classes and Jackson itself.
-keep class com.yausername.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-dontwarn com.fasterxml.jackson.**
-dontwarn org.apache.commons.**
-keep class org.apache.commons.** { *; }
