plugins {
    alias(libs.plugins.android.lib)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
}
android { namespace = "com.forexlab.data"; compileSdk = 35; defaultConfig { minSdk = 26; testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" } }
kotlin { jvmToolchain(17) }
android { sourceSets.getByName("androidTest").assets.srcDir("$projectDir/schemas") }
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
dependencies {
    api(project(":core:common"))
    api(project(":core:importer"))
    api(libs.room.ktx)
    implementation(libs.sqlite.framework)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.room.testing)
    ksp(libs.room.compiler)
    testImplementation(libs.junit)
}
