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
    id 'com.android.application'
    id 'aaosApps.buildLogic'
}

android {
    namespace "com.android.car.dashcam.app"

    defaultConfig {
        applicationId "com.android.car.dashcam.app"
        minSdkVersion 34
        targetSdkVersion 34
        versionCode 4
        versionName "0.0.4"
    }

    sourceSets {
        main {
            java.srcDirs = ['src']
            res.srcDirs = ['res']
            manifest.srcFile 'AndroidManifest.xml'
        }
    }

    buildTypes {
        release {
            minifyEnabled false
            proguardFiles getDefaultProguardFile('proguard-android-optimize.txt'), 'proguard-rules.pro'
        }
    }

    compileOptions {
        sourceCompatibility JavaVersion.VERSION_17
        targetCompatibility JavaVersion.VERSION_17
    }

    configurations.implementation {
        exclude group: 'org.jetbrains.kotlin', module: 'kotlin-stdlib-jdk8'
    }

    signingConfigs {
        platformGoogle {
            storeFile file(gradle.ext.platformGoogleCertPath)
            storePassword 'android'
            keyAlias 'androiddebugkey'
            keyPassword 'android'
        }
        platformAosp {
            storeFile file(gradle.ext.platformAospCertPath)
            storePassword 'android'
            keyAlias 'androiddebugkey'
            keyPassword 'android'
        }
    }

    flavorDimensions "signingkey"
    productFlavors {
        if (file(gradle.ext.platformGoogleCertPath).exists()) {
            platformGoogle {
                isDefault true
                dimension "signingkey"
                signingConfig signingConfigs.platformGoogle
            }
        }
        platformAosp {
            dimension "signingkey"
            signingConfig signingConfigs.platformAosp
        }
    }

    lintOptions {
        abortOnError false
    }
}

dependencies {
    implementation files(gradle.ext.lib_car_system_stubs)

    implementation "androidx.annotation:annotation:1.9.1"
    implementation 'androidx.appcompat:appcompat:1.7.0'
    implementation 'androidx.core:core:1.15.0'
    implementation "androidx.legacy:legacy-support-v4:1.0.0"

    implementation("androidx.lifecycle:lifecycle-livedata:2.8.7") {
        // b/394849939 - Workaround for b/343735749
        exclude group: "androidx.lifecycle", module: "lifecycle-viewmodel-desktop"
    }
    implementation "androidx.lifecycle:lifecycle-viewmodel:2.8.7"
    implementation 'androidx.lifecycle:lifecycle-viewmodel-android:2.8.7'

    implementation "androidx.constraintlayout:constraintlayout:2.2.0"
    implementation "androidx.cardview:cardview:1.0.0"
    implementation "androidx.recyclerview:recyclerview:1.3.2"

    implementation "com.google.android.material:material:1.12.0"

    implementation "com.google.dagger:hilt-android:2.48.1"
    annotationProcessor "com.google.dagger:hilt-compiler:2.48.1"

    implementation project(":car-dashcam-manager")
}
