plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.aistudio.apkagentpro.memorytarget"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.aistudio.apkagentpro.memorytarget"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}
