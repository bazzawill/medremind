-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.medremind.shared.model.**$$serializer { *; }
-keepclassmembers class com.medremind.shared.model.** {
    *** Companion;
}

# Strip verbose and debug logs from release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
