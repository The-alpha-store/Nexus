# Keep kotlinx.serialization models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.nexusforge.studio.**$$serializer { *; }
-keepclassmembers class com.nexusforge.studio.** { *** Companion; }
-keepclasseswithmembers class com.nexusforge.studio.** { kotlinx.serialization.KSerializer serializer(...); }
