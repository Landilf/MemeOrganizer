import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kover)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.androidx.room)
}

kover {
    currentProject {
        createVariant("business") {
            add("debug")
        }
    }
    reports {
        variant("business") {
            filters {
                val root = "ru.landilf.memeorganizer"
                includes {
                    classes(
                        "$root.domain.*",
                        "$root.data.*",
                        "$root.core.*",
                        "$root.presentation.*ViewModel",
                        "$root.presentation.*ViewModel\$*",
                        "$root.presentation.LibraryOrderingKt*",
                        "$root.presentation.indexing.ManualIndexingRequest*",
                        "$root.presentation.indexing.RemainingTimeSmoother*"
                    )
                }
                excludes {
                    classes(
                        "*_Impl", "*_Impl\$*",
                        "*_Factory", "*_Factory\$*", "*_Factory_Impl*",
                        "*_MembersInjector*", "*_HiltModules*", "*_ProvideFactory*"
                    )
                }
            }
        }
    }
}

val releaseSigningProperties = Properties().apply {
    val propertiesFile = rootProject.file("keystore.properties")
    if (propertiesFile.isFile) {
        propertiesFile.inputStream().use(::load)
    }
}

fun releaseSigningValue(propertyName: String, environmentName: String): String? =
    System.getenv(environmentName) ?: releaseSigningProperties.getProperty(propertyName)

val releaseStoreFile = releaseSigningValue("storeFile", "RELEASE_STORE_FILE")
val appVersionName = providers.gradleProperty("releaseVersionName").orElse("1.0.0").get()
val appVersionCode = providers.gradleProperty("releaseVersionCode").orElse("1000000").get().toIntOrNull()
    ?: error("releaseVersionCode must be an integer")

room {
    schemaDirectory("$projectDir/schemas")
}

val sharedSherpaAar = rootProject.layout.buildDirectory.file("sherpa-shared/sherpa-shared-2.0.3.aar")
val buildSharedSherpa = tasks.register<Exec>("buildSharedSherpa") {
    description = "Build Sherpa against the app's shared ONNX Runtime"
    inputs.file(rootProject.file("scripts/build_sherpa_shared.sh"))
    outputs.file(sharedSherpaAar)
    workingDir(rootProject.projectDir)
    environment("SHERPA_BUILD_DIR", rootProject.layout.buildDirectory.dir("sherpa-shared").get().asFile.absolutePath)
    commandLine("bash", "scripts/build_sherpa_shared.sh")
}

android {
    namespace = "ru.landilf.memeorganizer"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "ru.landilf.memeorganizer"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // The shared Sherpa build currently supports these three ABIs.
        ndk {
            abiFilters += setOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
        externalNativeBuild {
            cmake {
                arguments += "-DANDROID_STL=c++_shared"
            }
        }
    }

    signingConfigs {
        create("release") {
            storeFile = releaseStoreFile?.let(rootProject::file)
            storePassword = releaseSigningValue("storePassword", "RELEASE_STORE_PASSWORD")
            keyAlias = releaseSigningValue("keyAlias", "RELEASE_KEY_ALIAS")
            keyPassword = releaseSigningValue("keyPassword", "RELEASE_KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        jniLibs.excludes += "lib/x86/**"
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
        }
    }
    sourceSets {
        getByName("androidTest") {
            assets.directories.add("$projectDir/schemas")
        }
    }
}

androidComponents {
    onVariants(selector().withBuildType("debug")) { variant ->
        variant.outputs.forEach { output ->
            output.versionCode.set(1000000)
            output.versionName.set("1.0.0-dev")
        }
    }
}

dependencies {
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.room.runtime)
    // Android tests inherit the app runtime. Room migration serializers need core 1.8.1+.
    debugImplementation(platform(libs.kotlinx.serialization.bom))
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.onnxruntime.android)
    implementation(files(sharedSherpaAar).builtBy(buildSharedSherpa))
    implementation(libs.commons.compress)
    implementation(libs.djl.tokenizers)
    runtimeOnly(libs.djl.tokenizer.native)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.documentfile)

    implementation(libs.hilt.android)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.coroutines.test)
    implementation(libs.coroutines.android)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.coroutines.test)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.work.testing)
}
