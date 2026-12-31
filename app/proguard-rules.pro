# Keep Kotlinx Serialization models used for Wear Data Layer sync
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
-keep,includedescriptorclasses class com.medremind.app.data.pbs.**$$serializer { *; }
-keepclassmembers class com.medremind.app.data.pbs.** {
    *** Companion;
}

# Strip verbose and debug logs from release builds to prevent accidental diagnostic leakage
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
