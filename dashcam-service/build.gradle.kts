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

import java.io.IOException
import javax.xml.XMLConstants
import javax.xml.transform.stream.StreamSource
import javax.xml.validation.SchemaFactory
import org.xml.sax.SAXException

plugins {
    id("com.android.application")
    id("aaosApps.buildLogic")
}

aaosAppsBuildCfg { jdkToolchain.set(17) }

var applicationID = "com.android.car.dashcam.service"

android {
    namespace = applicationID

    defaultConfig {
        applicationId = applicationID
        minSdk = 31
        targetSdk = 34
        versionCode = 5
        versionName = "0.0.5"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    externalNativeBuild {
        cmake {
            path = file("cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            externalNativeBuild { cmake { cppFlags += listOf("-O3", "-DNDEBUG") } }
        }
        debug {
            isMinifyEnabled = false
            initWith(buildTypes.getByName("debug"))
            isJniDebuggable = true
            externalNativeBuild { ndkBuild { cFlags += listOf("-DDEBUG=1") } }
        }
    }

    sourceSets {
        getByName("main") {
            java.srcDirs("src")
            aidl.srcDirs("src")
            res.srcDirs("res")
            jni.srcDirs("cpp")
            manifest.srcFile("AndroidManifest.xml")
        }

        getByName("androidTest") {
            java.srcDirs("tests/androidtests")
            resources.srcDirs("tests/androidtests/resources")
        }
    }

    buildFeatures { aidl = true }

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

    lint { abortOnError = false }
}

dependencies {
    implementation("androidx.annotation:annotation:1.8.2")
    implementation("androidx.core:core:1.12.0")
    implementation("androidx.legacy:legacy-support-v4:1.0.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.lifecycle:lifecycle-livedata:2.6.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel:2.6.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("androidx.test.ext:junit:1.1.5")
    testImplementation("androidx.test.espresso:espresso-core:3.5.1")
    testImplementation("androidx.test:runner:1.5.1")
    testImplementation("androidx.test:rules:1.6.1")
    testImplementation("com.google.truth:truth:1.4.0")
    testImplementation("org.mockito:mockito-core:5.+")
    testImplementation("org.robolectric:robolectric:4.10")
    testImplementation(project(":car-dashcam-service"))

    androidTestImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
    androidTestImplementation("androidx.test:runner:1.5.1")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("com.google.truth:truth:1.4.0")
    androidTestImplementation("org.mockito:mockito-android:5.+")
    androidTestImplementation("org.robolectric:robolectric:4.10")
    androidTestImplementation(project(":car-dashcam-service"))

    compileOnly(files(gradle.extra["lib_system_stubs"]))
    compileOnly(files(gradle.extra["lib_car_system_stubs"]))
    implementation(project(":m3u8lib"))
}

abstract class ValidateXmlConfigTask : DefaultTask() {
    @get:InputFile abstract val xmlFile: RegularFileProperty

    @get:InputFile abstract val xsdFile: RegularFileProperty

    @TaskAction
    fun validateXmlConfig() {
        val xmlFile = xmlFile.get().asFile
        val xsdFile = xsdFile.get().asFile
        val factory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI)
        val schema = factory.newSchema(xsdFile)
        val validator = schema.newValidator()
        logger.info("Validating XML file: $xmlFile against schema: $xsdFile")

        try {
            validator.validate(StreamSource(xmlFile))
            logger.info("XML is valid against the schema")
        } catch (e: SAXException) {
            throw GradleException("XML validation failed: " + e.message)
        } catch (e: IOException) {
            throw GradleException("I/O error occurred: " + e.message)
        }
    }
}

val validateXmlConfig by
    tasks.registering(ValidateXmlConfigTask::class) {
        xmlFile = layout.projectDirectory.file("src/assets/config.xml")
        xsdFile = layout.projectDirectory.file("src/assets/config_schema.xsd")
    }

tasks.getByName("preBuild").dependsOn(validateXmlConfig)
