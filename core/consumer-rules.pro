# JNA reads and writes Structure fields and finds callbacks by reflection; the generated bindings
# (com.shellrs.core) call into the core through JNA, and Tls's JNI method names are bound to its class name
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class com.shellrs.core.** { *; }
-dontwarn java.awt.**

# Native code finds rustls-platform-verifier's Kotlin part through JNI (as its README says)
-keep, includedescriptorclasses class org.rustls.platformverifier.** { *; }
