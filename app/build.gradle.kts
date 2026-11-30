import java.util.Properties

plugins {
    id("com.google.devtools.ksp")
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
if (file("google-services.json").exists()) apply(plugin = "com.google.gms.google-services")
val rucConfig = Properties().apply {
    val configFile = rootProject.file("local.properties")
    if (configFile.exists()) configFile.inputStream().use { load(it) }
}
// Academic demo: read the provider credential locally, never from a worker-facing screen.
// This keeps it out of Git but does not make it unrecoverable from a compiled APK.
val decolectaToken = rucConfig.getProperty("DECOLECTA_TOKEN", "").trim().removePrefix("Bearer ").trim()
// HU13: modelo de Gemini para Firebase AI Logic. Se puede cambiar con GEMINI_MODEL en local.properties.
val geminiModel = rucConfig.getProperty("GEMINI_MODEL", "gemini-2.5-flash").trim()
require(geminiModel.matches(Regex("[a-z0-9.-]{3,60}"))) { "Revisa el formato de GEMINI_MODEL en local.properties." }
require(decolectaToken.isEmpty() || (decolectaToken.length in 8..2000 && decolectaToken.matches(Regex("[A-Za-z0-9._~+/=-]+")))) { "Revisa el formato de DECOLECTA_TOKEN en local.properties." }
android {
    namespace = "pe.edu.unmsm.siderurgica"
    compileSdk = 36
    defaultConfig {
        applicationId = "pe.edu.unmsm.siderurgica"
        minSdk = 26
        targetSdk = 35
        buildConfigField("String", "DECOLECTA_TOKEN", "\"$decolectaToken\"")
        buildConfigField("String", "GEMINI_MODEL", "\"$geminiModel\"")
        versionCode = 8
        versionName = "0.7.0-sprint4-HU13"
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}
dependencies {
    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    ksp("androidx.room:room-compiler:2.7.2")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.google.firebase:firebase-storage")
    implementation("com.google.firebase:firebase-messaging")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.robolectric:robolectric:4.14.1")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core:1.7.6")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.4")
    implementation("io.insert-koin:koin-android:3.5.6")
    implementation("io.insert-koin:koin-androidx-compose:3.5.6")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.1")
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    // HU13 · IA 2 y 3: Gemini mediante Firebase AI Logic
    implementation("com.google.firebase:firebase-ai:18.2.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    // HU13 · App Check (AI Logic lo exige): proveedor debug para pruebas y Play Integrity para Play Store
    implementation("com.google.firebase:firebase-appcheck:20.1.0")
    implementation("com.google.firebase:firebase-appcheck-debug:20.1.0")
    implementation("com.google.firebase:firebase-appcheck-playintegrity:20.1.0")
    implementation("com.patrykandpatrick.vico:compose:2.1.3")
    implementation("com.patrykandpatrick.vico:compose-m3:2.1.3")
    testImplementation("junit:junit:4.13.2")
}
