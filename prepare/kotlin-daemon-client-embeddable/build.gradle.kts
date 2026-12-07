description = "Kotlin Daemon (for using with embeddable compiler)"

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    `java`
}

dependencies {
    embedded(project(":kotlin-daemon-client")) { isTransitive = false }
}

publish()

runtimeJar(rewriteDefaultJarDepsToShadedCompiler())

sourcesJar()
javadocJar()
