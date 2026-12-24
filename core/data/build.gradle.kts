plugins {
    alias(libs.plugins.android.lib)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
}
android { namespace = "com.forexlab.data"; compileSdk = 35; defaultConfig { minSdk = 26; testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" } }
kotlin { jvmToolchain(17) }
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
dependencies {
    api(project(":core:common"))
    api(libs.room.ktx)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.test.runner)
    ksp(libs.room.compiler)
    testImplementation(libs.junit)
}
