// Adapted build file for the SoftEther-Android-Module submodule
// (hoang-rio/SoftEther-Android-Module @ 7310cb8af751b0ce176615b6d9ed61d8c2d0826d).
// The submodule's own build.gradle (Groovy) is NOT used: it reads
// root-project ext properties (compileSdkVersion / minSdkVersion /
// targetSdkVersion) that this repo does not define, and it pins a CMake
// version (3.22.1) that AGP would look for in the SDK — the workflow
// installs CMake via apt instead, like the :openvpn module. This file
// is identical to upstream except for those two fixes, plus the
// dependency versions now come from this repo's `libs` catalog (which
// pins exactly the versions upstream uses: core-ktx 1.19.1,
// kotlinx-coroutines 1.11.0, AGP 9.5.2, Kotlin 2.5.0).
// The submodule itself stays pristine at its pinned commit; only the CI
// working copy is patched — the workflow copies this file over
// softether/build.gradle.kts and removes softether/build.gradle (the
// original Groovy file), before Gradle runs. Do NOT edit the
// submodule's build file; update this file instead.

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "vn.unlimit.softether"
    // Tartarus Portal: 37, to match the app module (the module's host
    // app sets this from its own ext properties).
    compileSdk = 37
    // Tartarus Portal: pin NDK 29, like the :openvpn module — the
    // workflow installs NDK 29 and 30, and 29 is the proven one for
    // native builds in this repo.
    ndkVersion = "29.0.14206865"

    defaultConfig {
        minSdk = 29
        // Tartarus Portal: no targetSdk here — a library module has no
        // targetSdk in AGP 9 (it was removed); the :openvpn adapted file
        // says the same. Setting it fails configuration with
        // "Unresolved reference 'targetSdk'" (build 17).

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")

        externalNativeBuild {
            cmake {
                cppFlags("-O2", "-fPIC", "-std=c++17")
                cFlags("-O2", "-fPIC")
                arguments("-DANDROID_STL=c++_shared")
            }
        }
        ndk {
            abiFilters += listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
        }
    }

    externalNativeBuild {
        cmake {
            path = File("src/main/cpp/CMakeLists.txt")
            // No `version` here on purpose: upstream pins 3.22.1, but
            // AGP would then look for exactly that version in the SDK
            // (it is not installed there) and fail. Without a version
            // AGP uses the system CMake the workflow installs via apt
            // (3.28+), which satisfies the CMakeLists minimum of 3.22.1
            // — the same mechanism the :openvpn module relies on.
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        debug {
            // Tartarus Portal: no isDebuggable here — AGP 9 rejects it in
            // this library's debug block (build 17: "Unresolved reference
            // 'isDebuggable'"); debug builds are debuggable by default.
            externalNativeBuild {
                cmake {
                    cppFlags("-O0", "-g")
                    cFlags("-O0", "-g")
                }
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    // BouncyCastle: the module's pinned version; there is no
    // libs-catalog entry for it.
    implementation("org.bouncycastle:bcprov-jdk15on:1.70")

    // Kotlin coroutines
    implementation(libs.kotlinx.coroutines.android)

    // Test dependencies (only the :softether module's own tests use
    // these; the app's unit-test task does not run them).
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:rules:1.7.0")
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.kotlinx.coroutines.android)
}
