// Builds the stand-in header generator (Header.kt) used by ../make_headers.sh.
pluginManagement {
    repositories {
        providers.gradleProperty("kosabi.mavenCentralUrl").orNull?.let { maven { url = uri(it) } } ?: mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        providers.gradleProperty("kosabi.mavenCentralUrl").orNull?.let { maven { url = uri(it) } } ?: mavenCentral()
    }
}
rootProject.name = "kosabi-standin-headers"
