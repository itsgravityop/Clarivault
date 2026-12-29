# Keep JNI callbacks used by llama_jni.cpp
-keep class app.clarivault.ai.LlamaNativeBridge { *; }
-keep class app.clarivault.ai.LlamaTokenCallback { *; }

# Keep Kotlinx Serialization models for AI structured tool actions
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class app.clarivault.ai.** {
    kotlinx.serialization.KSerializer serializer(...);
}
