# External policy JARs link against these at runtime
-keep class com.deezer.caupain.** { *; }
-keep class kotlin.** { *; }

# Accessed from native code
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }

# Optional TLS providers referenced by OkHttp
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**

# Mordant's FFM backend needs Java 22, we build on an older JDK
-dontwarn java.lang.foreign.**
