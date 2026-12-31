pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "QwenOfflineAI"
include(":app")
include(":llama-runtime")
project(":llama-runtime").projectDir = file("third_party/llama.cpp/examples/llama.android/lib")
