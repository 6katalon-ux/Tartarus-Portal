pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
    // Tartarus Portal: the ics-openvpn submodule references a version
    // catalog named `libVersions`, which upstream does not ship — see
    // gradle/libVersions.versions.toml. The existing `libs` catalog is
    // untouched.
    versionCatalogs {
        create("libVersions") {
            from(files("gradle/libVersions.versions.toml"))
        }
    }
}

rootProject.name = "v2rayNG"
include(":app")
include(":openvpn")
// The ics-openvpn library module lives in the submodule's main/
// directory, not the repo root — point the :openvpn project there.
project(":openvpn").projectDir = File(settingsDir, "openvpn/main")
// Use our adapted build file (gradle/openvpn-build.gradle.kts) instead of
// the submodule's own: upstream sets targetSdk in a library (removed in
// AGP 9) and uses deprecated kotlinOptions.jvmTarget. The submodule itself
// stays pristine at the pinned commit. NOTE: ProjectDescriptor.buildFile is
// a read-only val, so this cannot be pointed at here — the workflow copies
// gradle/openvpn-build.gradle.kts over openvpn/main/build.gradle.kts right
// after checkout (step "Use adapted OpenVPN build file"), before Gradle runs.
include(":softether")
// The SoftEther-Android-Module submodule is an Android library whose own
// build.gradle needs root-project ext properties (compileSdkVersion /
// minSdkVersion / targetSdkVersion) and the Kotlin plugin applied by its
// host app, so it cannot be used as-is in this repo. Use our adapted
// build file (gradle/softether-build.gradle.kts) instead: the workflow
// copies it over softether/build.gradle.kts and removes the original
// softether/build.gradle (Groovy) right after checkout (step "Use adapted
// SoftEther build file"), before Gradle runs. The submodule itself stays
// pristine at its pinned commit.
project(":softether").projectDir = File(settingsDir, "softether")
