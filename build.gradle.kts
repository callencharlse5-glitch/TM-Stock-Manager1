plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.tmcyber.stockmanager"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.tmcyber.stockmanager"
        minSdk = 23
        targetSdk = 35
        versionCode = 2
        versionName = "1.1"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
} 

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
}
