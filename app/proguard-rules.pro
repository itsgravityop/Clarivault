# Keep JNI callbacks used by llama_jni.cpp
-keep class app.stillnote.ai.LlamaNativeBridge { *; }
-keep class app.stillnote.ai.LlamaTokenCallback { *; }

# Keep Kotlinx Serialization models for AI structured tool actions
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class app.stillnote.ai.** {
    kotlinx.serialization.KSerializer serializer(...);
}
