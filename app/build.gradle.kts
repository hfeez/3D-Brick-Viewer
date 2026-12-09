plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "id.hfeez.brickviewer"
    compileSdk = 34
    defaultConfig {
        applicationId = "id.hfeez.brickviewer"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "0.2"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.webkit:webkit:1.11.0")
    implementation("net.lingala.zip4j:zip4j:2.11.5")
}
