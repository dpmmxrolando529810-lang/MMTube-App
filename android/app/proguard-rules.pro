# MMTube R8 Full Mode Rules (Zero-Reflection + JNI Safe)
-keep class com.mmtube.app.nativecore.NativeEngine { *; }
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keep,includedescriptorclasses class com.mmtube.app.data.**$$serializer { *; }
-keepclassmembers class com.mmtube.app.data.** {
    *** Companion;
}
