plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace="com.xihe.yitong"
    compileSdk=36
    defaultConfig {
        applicationId="com.xihe.yitong"
        minSdk=27
        targetSdk=36
        versionCode=15
        versionName="1.3.1"
        ndk { abiFilters += setOf("arm64-v8a","x86_64") }
    }
    compileOptions {
        sourceCompatibility=JavaVersion.VERSION_17
        targetCompatibility=JavaVersion.VERSION_17
    }
    androidResources { noCompress += listOf("gguf","onnx") }
    if (providers.gradleProperty("offlineBundle").isPresent) {
        sourceSets["main"].assets.srcDir("offline")
    }
    buildTypes { release { isMinifyEnabled=false; isDebuggable=false } }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    implementation(files("libs/ort.aar"))
}
