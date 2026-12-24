pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories {
    google(); mavenCentral()
    // Thư viện máy in iMin chỉ có trên jitpack; không lấy gì khác từ đây.
    maven("https://jitpack.io") { content { includeGroup("com.github.iminsoftware") } }
} }
rootProject.name = "CatDay_DG"
include(":app")
