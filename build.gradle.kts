// Archivo raíz: solo declara plugins; cada módulo los aplica.
plugins {
    alias(libs.plugins.android.application) apply false
    // Fija KGP 2.5.0 para el Kotlin integrado de AGP 9 (no se aplica en ningún módulo).
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room) apply false
}
