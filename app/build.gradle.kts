// SPDX-License-Identifier: GPL-3.0-or-later
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "jp.awai.ime"
    compileSdk = 36
    defaultConfig {
        applicationId = "jp.awai.ime"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "0.2.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }
    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release {
            // Keep Git clones and exported source archives byte-identical before signing.
            vcsInfo { include = false }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        jniLibs.keepDebugSymbols += listOf("**/libMeltypeNative.so", "**/libmeltype_jni.so", "**/libmozc.so")
    }
}
kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":mozc"))
    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.test.json)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.junit)
}
val checkEngine by tasks.registering {
    val libs = files(listOf("arm64-v8a", "x86_64").flatMap { abi ->
        listOf("MeltypeNative","meltype_jni").map { "src/main/jniLibs/$abi/lib$it.so" }
    })
    inputs.files(libs)
    doLast {
        check(libs.all { it.isFile && it.length() > 0 }) { "先に tools/build-engine.sh を実行してください。" }
    }
}
tasks.named("preBuild") { dependsOn(checkEngine) }
