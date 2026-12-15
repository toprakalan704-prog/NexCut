# NexCut Mobile release rules. Keep this list short and specific.

# Media3: most of the library ships consumer rules. Transformer/effect look up
# some encoder and effect classes reflectively.
-keep class androidx.media3.effect.** { *; }
-keep class androidx.media3.transformer.DefaultEncoderFactory { *; }
-keep class androidx.media3.decoder.** { *; }
-dontwarn androidx.media3.**

# Credential Manager loads the Play Services provider by class name.
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }

# supabase-kt / Ktor / kotlinx.serialization.
# supabase-kt ships its own consumer rules; these cover serializers it resolves by reflection.
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class ** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class io.github.jan.supabase.**$$serializer { *; }
-keepclassmembers class io.github.jan.supabase.** { *** Companion; }
-keep class io.ktor.client.engine.android.AndroidEngineContainer { *; }
-dontwarn org.slf4j.**
-dontwarn io.ktor.**
-dontwarn java.lang.management.**

# Readable crash stack traces you can map with mapping.txt (kept locally, never uploaded).
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile
