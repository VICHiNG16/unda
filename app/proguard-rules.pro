# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class app.undertone.**$$serializer { *; }
-keepclassmembers class app.undertone.** { *** Companion; }
-keep,includedescriptorclasses class io.github.jan.supabase.**$$serializer { *; }
-keepclassmembers class io.github.jan.supabase.** { *** Companion; }
-keep class kotlinx.datetime.** { *; }

# Ktor / Supabase / OkHttp
-dontwarn io.ktor.**
-dontwarn io.github.jan.supabase.**
-dontwarn org.slf4j.**
-dontwarn okhttp3.**
-dontwarn okio.**
