// Copyright (C) 2024 The Android Open Source Project
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.
//

plugins {
    id("com.android.library")
    id("aaosApps.buildLogic")
}

android {
    namespace = "com.android.car.dashcam.m3u8lib"

    defaultConfig {
        minSdk = 34
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
        }

        getByName("debug") {
            isMinifyEnabled = false
        }
    }

    // Add this block to allow the use of Java 8 features
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    configurations.getByName("implementation").apply {
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib-jdk8")
    }

    sourceSets.getByName("main") {
        java.srcDirs("src")
        manifest.srcFile("AndroidManifest.xml")
    }

    signingConfigs {
        create("platformGoogle") {
            storeFile = file(gradle.extra["platformGoogleCertPath"].toString())
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        create("platformAosp") {
            storeFile = file(gradle.extra["platformAospCertPath"].toString())
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    flavorDimensions += listOf("signingkey")
    productFlavors {
        if (file(gradle.extra["platformGoogleCertPath"].toString()).exists()) {
            create("platformGoogle") {
                isDefault = true
                dimension = "signingkey"
                signingConfig = signingConfigs.getByName("platformGoogle")
            }
        }
        create("platformAosp") {
            dimension = "signingkey"
            signingConfig = signingConfigs.getByName("platformAosp")
        }
    }

    lint {
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.annotation:annotation:1.8.2")
    implementation("androidx.core:core:1.13.1")
    implementation("androidx.legacy:legacy-support-v4:1.0.0")
}