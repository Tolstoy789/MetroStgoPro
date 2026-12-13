# Reglas adicionales de R8. Hilt, Room y kotlinx.serialization traen sus propias reglas.

# LiteRT-LM llama clases Kotlin desde código nativo (JNI): no renombrarlas ni quitarlas.
-keep class com.google.ai.edge.litertlm.** { *; }
-dontwarn com.google.ai.edge.litertlm.**
