plugins {
    alias(libs.plugins.android.app)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose)
}
android {
    namespace = "com.forexlab"; compileSdk = 35
    defaultConfig { applicationId = "com.forexlab"; minSdk = 26; targetSdk = 35; versionCode = 1; versionName = "0.1"; testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" }
    buildFeatures { compose = true; buildConfig = true }
}
kotlin { jvmToolchain(17) }
dependencies {
    implementation(project(":core:data"))
    implementation(project(":core:importer"))
    implementation(platform(libs.compose.bom))
    implementation(libs.material3)
    implementation(libs.activity)
    implementation(libs.navigation)
    implementation(libs.coroutines)
    implementation(libs.foundation)
    implementation(libs.work)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.test)
    androidTestImplementation(libs.test.runner)
    debugImplementation(libs.compose.manifest)
}
