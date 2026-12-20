# MMTube R8 Full Mode Rules (Zero-Reflection + JNI + Cronet HTTP/3 Safe)
-keep class com.mmtube.app.nativecore.NativeEngine { *; }
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keep,includedescriptorclasses class com.mmtube.app.data.**$$serializer { *; }
-keepclassmembers class com.mmtube.app.data.** {
    *** Companion;
}

# Chromium Cronet Native JNI & HTTP/3 QUIC Bridge
-keep class org.chromium.** { *; }
-keep class com.google.net.cronet.** { *; }
-dontwarn org.chromium.**
-dontwarn com.google.net.cronet.**
