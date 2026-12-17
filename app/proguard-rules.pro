# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.fourat.masar.**$$serializer { *; }
-keepclassmembers class com.fourat.masar.** { *** Companion; }
-keepclasseswithmembers class com.fourat.masar.** { kotlinx.serialization.KSerializer serializer(...); }
# MapLibre
-keep class org.maplibre.** { *; }
-dontwarn org.maplibre.**
