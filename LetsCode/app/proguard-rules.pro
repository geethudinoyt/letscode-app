# PDFBox-Android
-keep class com.tom_roush.pdfbox.** { *; }
-dontwarn com.tom_roush.pdfbox.**
-dontwarn org.apache.**
-dontwarn javax.**

# MediaPipe LLM Inference (JNI + AutoValue models)
-keep class com.google.mediapipe.** { *; }
-dontwarn com.google.mediapipe.**

# Guava ListenableFuture used by MediaPipe
-dontwarn com.google.common.**
-dontwarn javax.annotation.**

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.letscode.buddy.** {
    @kotlinx.serialization.Serializable <fields>;
}
-keep,includedescriptorclasses class com.letscode.buddy.**$$serializer { *; }
