plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose"); id("com.google.devtools.ksp") }
android {
 namespace = "com.photolab.personal"
 compileSdk = 35
 defaultConfig { applicationId = "com.photolab.personal"; minSdk = 29; targetSdk = 35; versionCode = 16; versionName = "0.1.0-dev16"
  // DEV15: S25 (arm64-v8a) only — drop x86/x86_64/armeabi-v7a native libraries to shrink the debug APK.
  ndk { abiFilters += listOf("arm64-v8a") }
 }
 buildFeatures { compose = true }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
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
 testImplementation("junit:junit:4.13.2")
}
