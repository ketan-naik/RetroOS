plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.retroos.launcher"
    compileSdk = 35
    defaultConfig { applicationId = "com.retroos.launcher"; minSdk = 28; targetSdk = 35; versionCode = 20; versionName = "2.0.0" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildTypes { release { isMinifyEnabled = false } }
}
