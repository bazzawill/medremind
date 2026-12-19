-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keep,includedescriptorclasses class com.medremind.shared.model.**$$serializer { *; }
-keepclassmembers class com.medremind.shared.model.** {
    *** Companion;
}
