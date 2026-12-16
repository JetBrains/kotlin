description = "Kotlin Daemon client (for using with embeddable daemon)"

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    `java`
}

dependencies {
    embedded(project(":kotlin-daemon-client")) { isTransitive = false }
    runtimeOnly(project(":kotlin-daemon-embeddable"))
}

publish()

runtimeJar(rewriteDefaultJarDepsToShadedCompiler {
    relocate("kotlinx.serialization", "org.jetbrains.kotlin.buildtools.internal.serialization")
}) {
    exclude("org/jetbrains/kotlin/daemon/common/**") // already in kotlin-daemon-embeddable
}

sourcesJar()
javadocJar()
