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

apply plugin: 'com.android.library'
apply plugin: 'aaosApps.buildLogic'

android {
    namespace "com.android.car.dashcam.manager"

    defaultConfig {
        minSdkVersion 34
        targetSdkVersion 34
        versionCode 4
        versionName "0.0.4"
    }

    externalNativeBuild {
        cmake {
            path file('cpp/CMakeLists.txt')
            version '3.22.1'
        }
    }

    buildTypes {
        release {
            minifyEnabled true
            externalNativeBuild {
                cmake {
                    cppFlags "-O3", "-DNDEBUG"
                }
            }
        }

        debug {
            minifyEnabled false
            debuggable true
            initWith debug
            jniDebuggable true
            externalNativeBuild {
                ndkBuild {
                    cFlags "-DDEBUG=1"
                }
            }
        }
    }

    // Add this block to allow the use of Java 8 features
    compileOptions {
        sourceCompatibility JavaVersion.VERSION_17
        targetCompatibility JavaVersion.VERSION_17
    }

    configurations.implementation {
        exclude group: 'org.jetbrains.kotlin', module: 'kotlin-stdlib-jdk8'
    }

    buildFeatures {
        aidl = true
    }

    sourceSets {
        main {
            java.srcDirs = ['src']
            aidl.srcDirs = ['src']
            res.srcDirs = ['res']
            jni.srcDirs = ['cpp']
            manifest.srcFile 'AndroidManifest.xml'
        }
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
    implementation "androidx.annotation:annotation:1.8.2"
    implementation "androidx.core:core:1.12.0"
    implementation "androidx.legacy:legacy-support-v4:1.0.0"

    compileOnly files(gradle.ext.lib_car_system_stubs)
    implementation project(':m3u8lib')
}