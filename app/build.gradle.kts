import java.io.File
import java.util.Properties

plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose"); id("com.google.devtools.ksp") }

// DEV17: fixed signing key so every CI build can overwrite-install the previous one.
// Values come from environment variables or a local signing.properties file (never committed:
// see .gitignore). Without a usable key the build falls back to the default debug signing key, so a
// plain local or CI build always works.
//   PHOTOLAB_KEYSTORE_PATH      absolute path or path relative to the repo root (.p12 / .jks)
//   PHOTOLAB_KEYSTORE_PASSWORD
//   PHOTOLAB_KEY_ALIAS
//   PHOTOLAB_KEY_PASSWORD
val localSigning = Properties().apply {
    val f = rootProject.file("signing.properties")
    if (f.isFile) f.inputStream().use { load(it) }
}
fun signingValue(name: String): String? =
    (System.getenv(name) ?: localSigning.getProperty(name))?.trim()?.takeIf { it.isNotEmpty() }
val fixedStoreFile: File? = signingValue("PHOTOLAB_KEYSTORE_PATH")?.let { raw ->
    val f = File(raw)
    if (f.isAbsolute) f else rootProject.file(raw)
}?.takeIf { it.isFile }
val fixedStorePassword = signingValue("PHOTOLAB_KEYSTORE_PASSWORD")
val fixedKeyAlias = signingValue("PHOTOLAB_KEY_ALIAS")
val fixedKeyPassword = signingValue("PHOTOLAB_KEY_PASSWORD")
val hasFixedSigning = fixedStoreFile != null && fixedStorePassword != null && fixedKeyAlias != null && fixedKeyPassword != null
if (hasFixedSigning) {
    logger.lifecycle("PhotoLab signing: fixed key (alias=$fixedKeyAlias, file=${fixedStoreFile!!.name})")
} else {
    logger.lifecycle("PhotoLab signing: default debug key (set PHOTOLAB_KEYSTORE_* to use the fixed key)")
}

android {
 namespace = "com.photolab.personal"
 compileSdk = 35
 defaultConfig { applicationId = "com.photolab.personal"; minSdk = 29; targetSdk = 35; versionCode = 17; versionName = "0.1.0-dev17"
  // DEV15: S25 (arm64-v8a) only — drop x86/x86_64/armeabi-v7a native libraries to shrink the debug APK.
  ndk { abiFilters += listOf("arm64-v8a") }
 }
 buildFeatures { compose = true }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
 signingConfigs {
  if (hasFixedSigning) {
   create("fixed") {
    storeFile = fixedStoreFile
    storePassword = fixedStorePassword
    keyAlias = fixedKeyAlias
    keyPassword = fixedKeyPassword
    enableV1Signing = true
    enableV2Signing = true
   }
  }
 }
 buildTypes {
  getByName("debug") {
   if (hasFixedSigning) signingConfig = signingConfigs.getByName("fixed")
  }
  getByName("release") {
   if (hasFixedSigning) signingConfig = signingConfigs.getByName("fixed")
  }
 }
}
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
dependencies {
 implementation(platform("androidx.compose:compose-bom:2024.12.01"))
 implementation("androidx.activity:activity-compose:1.9.3")
 implementation("androidx.compose.material3:material3")
 implementation("androidx.compose.material:material-icons-core")
 implementation("androidx.compose.ui:ui")
 implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
 implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
 implementation("androidx.room:room-runtime:2.6.1")
 implementation("androidx.room:room-ktx:2.6.1")
 ksp("androidx.room:room-compiler:2.6.1")
 // DEV14: bundled (standalone, offline) ML Kit models — no Play Services network download at runtime.
 // Their transitive manifests declare INTERNET / ACCESS_NETWORK_STATE; AndroidManifest.xml removes both.
 implementation("com.google.mlkit:image-labeling:17.0.9")
 implementation("com.google.mlkit:face-detection:16.1.7")
 // DEV16: offline video compression (Media3 Transformer). Its transitive manifests only add
 // ACCESS_NETWORK_STATE (no INTERNET), already removed in AndroidManifest.xml.
 implementation("androidx.media3:media3-transformer:1.5.1")
 implementation("androidx.media3:media3-effect:1.5.1")
 implementation("androidx.media3:media3-common:1.5.1")
 // DEV17: on-device face embedding (Intel face-reidentification-retail-0095, bundled .tflite asset — see
 // MODEL_LICENSE.md). TFLite adds no permissions; the ABI filter keeps only the arm64-v8a native library.
 implementation("org.tensorflow:tensorflow-lite:2.16.1")
 testImplementation("junit:junit:4.13.2")
}
