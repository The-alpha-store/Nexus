# Keep kotlinx.serialization models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.willykez.nexusforge.**$$serializer { *; }
-keepclassmembers class com.willykez.nexusforge.** { *** Companion; }
-keepclasseswithmembers class com.willykez.nexusforge.** { kotlinx.serialization.KSerializer serializer(...); }
