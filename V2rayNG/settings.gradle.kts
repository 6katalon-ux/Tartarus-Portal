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
