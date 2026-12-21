# MMTube R8 Full Mode Rules (Zero-Reflection + JNI + Cronet HTTP/3 + Auto-Updater Safe)
-keep class com.mmtube.app.nativecore.NativeEngine { *; }
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keep,includedescriptorclasses class com.mmtube.app.data.**$$serializer { *; }
-keep,includedescriptorclasses class com.mmtube.app.updater.**$$serializer { *; }
-keepclassmembers class com.mmtube.app.data.** {
    *** Companion;
}
-keepclassmembers class com.mmtube.app.updater.** {
    *** Companion;
}

# Chromium Cronet Native JNI & HTTP/3 QUIC Bridge
-keep class org.chromium.** { *; }
-keep class com.google.net.cronet.** { *; }
-dontwarn org.chromium.**
-dontwarn com.google.net.cronet.**
