plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
}

// Firma fija opcional (CI): si existen estas variables, debug y release se firman con la misma llave,
// así cada APK nuevo se instala encima del anterior sin perder datos. Sin ellas se usa la llave
// de depuración de la máquina.
val metroKeystore: File? = System.getenv("METRO_KEYSTORE_FILE")?.let { file(it) }?.takeIf { it.exists() }

android {
    namespace = "com.metrostgo.app"
    // Compose 1.13 exige compilar contra Android 37.1 o superior (AAR metadata).
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.metrostgo.app"
        minSdk = 26
        targetSdk = 37
        // En CI cada compilación sube el versionCode, para que Android la reconozca como actualización.
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionName = "0.2.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }
    }

    signingConfigs {
        if (metroKeystore != null) {
            create("metro") {
                storeFile = metroKeystore
                storePassword = System.getenv("METRO_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("METRO_KEY_ALIAS") ?: "metrostgo"
                keyPassword = System.getenv("METRO_KEY_PASSWORD") ?: System.getenv("METRO_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            if (metroKeystore != null) signingConfig = signingConfigs.getByName("metro")
        }
        release {
            // Sin llave fija se firma con la de depuración, para que el APK release igual se pueda instalar.
            signingConfig = signingConfigs.getByName(if (metroKeystore != null) "metro" else "debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    packaging {
        jniLibs { pickFirsts.add("**/liblitertlm_jni.so") }
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

// Los tests validan data/metro-pack.json (el paquete que descarga la app).
// Para regenerarlo desde los catálogos: ./gradlew :app:testDebugUnitTest -PwritePack
tasks.withType<Test>().configureEach {
    systemProperty("metro.pack.path", rootProject.file("data/metro-pack.json").absolutePath)
    if (project.hasProperty("writePack")) systemProperty("metro.pack.write", "true")
}

dependencies {
    // AndroidX base
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    // Jetpack Compose (Material 3)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    // Hilt 2.61 trae kotlin-metadata-jvm 2.4; Kotlin 2.5 necesita la versión 2.5 para el paso de agregación.
    ksp(libs.kotlin.metadata.jvm)
    annotationProcessor(libs.kotlin.metadata.jvm)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.navigation.compose)

    // Persistencia offline
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)

    // Ubicación y permisos
    implementation(libs.play.services.location)
    implementation(libs.accompanist.permissions)

    // IA local (Gemini Nano en el teléfono, sin internet)
    implementation(libs.mlkit.genai.prompt)
    implementation(libs.litertlm.android)

    // Kotlin
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.serialization.json)

    // Tests unitarios (JVM)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
