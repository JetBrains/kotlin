plugins {
    kotlin("jvm")
}

dependencies {
    // The included build's `:library` project substitutes this module
    implementation("tools:library:1.0")
}
