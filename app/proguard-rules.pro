# Cutvia Mobile release rules. Keep this list short and specific.

# Media3: most of the library ships consumer rules. Transformer/effect look up
# some encoder and effect classes reflectively.
-keep class androidx.media3.effect.** { *; }
-keep class androidx.media3.transformer.DefaultEncoderFactory { *; }
-keep class androidx.media3.decoder.** { *; }
-dontwarn androidx.media3.**

# Readable crash stack traces you can map with mapping.txt (kept locally, never uploaded).
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile
