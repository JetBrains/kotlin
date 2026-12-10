description = "Kotlin Daemon (for using with embeddable compiler)"

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    `java`
}

dependencies {
    embedded(project(":kotlin-daemon")) { isTransitive = false }
}

publish()

runtimeJar(rewriteDefaultJarDepsToShadedCompiler {
    relocate("kotlinx.serialization", "org.jetbrains.kotlin.buildtools.internal.serialization")
})

sourcesJar()
javadocJar()
