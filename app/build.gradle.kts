plugins {
 id("com.android.application")
 id("org.jetbrains.kotlin.android")
 id("org.jetbrains.kotlin.plugin.compose")
}
android {
 namespace = "com.hiwilli.minerscalculator"
 compileSdk = 35
 defaultConfig {
  applicationId = "com.hiwilli.minerscalculator"
  minSdk = 26
  targetSdk = 35
  // В CI номер версии берётся из номера запуска, чтобы каждое обновление ставилось поверх старого
  val ciVersionCode = System.getenv("VERSION_CODE")?.toIntOrNull()
  versionCode = ciVersionCode ?: 1
  versionName = if (ciVersionCode != null) "1.0.$ciVersionCode" else "1.0"
 }
 // Постоянный ключ подписи: путь и пароли из переменных окружения (GitHub Secrets / локальный env-файл).
 // Без них release подписывается debug-ключом, чтобы сборка не ломалась.
 val releaseKeystore = System.getenv("SIGNING_KEYSTORE_PATH")?.let { file(it) }?.takeIf { it.exists() }
 signingConfigs {
  if (releaseKeystore != null) {
   create("release") {
    storeFile = releaseKeystore
    storePassword = System.getenv("SIGNING_STORE_PASSWORD")
    keyAlias = System.getenv("SIGNING_KEY_ALIAS")
    keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
   }
  }
 }
 buildTypes {
  release {
   isMinifyEnabled = false
   signingConfig = if (releaseKeystore != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
  }
 }
 buildFeatures { compose = true }
 compileOptions {
  sourceCompatibility = JavaVersion.VERSION_17
  targetCompatibility = JavaVersion.VERSION_17
 }
 kotlinOptions { jvmTarget = "17" }
}
dependencies {
 implementation(platform("androidx.compose:compose-bom:2024.12.01"))
 implementation("androidx.activity:activity-compose:1.10.0")
 implementation("androidx.compose.ui:ui")
 implementation("androidx.compose.ui:ui-tooling-preview")
 implementation("androidx.compose.material3:material3")
 implementation("androidx.compose.foundation:foundation")
 implementation("androidx.compose.material:material-icons-extended")
 debugImplementation("androidx.compose.ui:ui-tooling")
 testImplementation("junit:junit:4.13.2")
 testImplementation("org.json:json:20240303")
}
