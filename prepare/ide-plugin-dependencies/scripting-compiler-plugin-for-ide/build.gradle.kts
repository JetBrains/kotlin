plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
}

publishJarsForIde(
    listOf(
        ":kotlin-scripting-compiler",
        ":kotlin-scripting-compiler-psi"
    )
)
