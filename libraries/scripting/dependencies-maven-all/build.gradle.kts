import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import org.gradle.internal.jvm.Jvm

description = "Shaded Maven dependencies resolver"

val jarBaseName = the<BasePluginExtension>().archivesName

val embedded = configurations.embedded.get()

embedded.apply {
    exclude("org.slf4j", "slf4j-api")
}

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
}

val proguardLibraryJars = configurations.create("proguardLibraryJars") {
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
    }
}

dependencies {
    api(project(":kotlin-scripting-dependencies"))
    proguardLibraryJars(project(":kotlin-scripting-dependencies"))

    embedded(project(":kotlin-scripting-dependencies-maven")) { isTransitive = false }

    embedded(libs.guava) { isTransitive = false }
    embedded(libs.guava.failureaccess) { isTransitive = false }
    embedded("org.apache.maven.resolver:maven-resolver-connector-basic:2.0.26")
    embedded("org.apache.maven.resolver:maven-resolver-transport-file:2.0.26")
    embedded("org.apache.maven.resolver:maven-resolver-transport-apache:2.0.26")
    embedded("org.apache.maven.resolver:maven-resolver-impl:2.0.26")
    embedded("org.apache.maven:maven-core:3.10.2")
    embedded(libs.apache.commons.io)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)

    testRuntimeOnly("org.slf4j:slf4j-nop:2.0.17")
    testImplementation(project(":kotlin-scripting-dependencies-maven-all"))

    constraints {
        embedded(libs.apache.commons.lang)
        embedded("org.ow2.asm:asm:9.11.1") {
            because("CVE-2026-110260, see KT-91295")
        }
    }
}

sourceSets {
    "main" {}
    "test" { projectDefault() }
}

publish()

sourcesJar()
javadocJar()

tasks.test {
    useJUnitPlatform()
}

val mavenPackagesToRelocate = listOf(
    "org.eclipse",
    "org.codehaus",
    "org.jsoup",
    "afu",
    "org.aopalliance",
    "org.checkerframework",
    "org.sonatype"
)

val relocatedJar = tasks.register<ShadowJar>("relocatedJar") {
    configurations = listOf(embedded)
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
    destinationDirectory.set(layout.buildDirectory.dir("libs"))
    archiveClassifier.set("relocated")

    if (kotlinBuildProperties.relocation) {
        (packagesToRelocate + mavenPackagesToRelocate).forEach {
            relocate(it, "$kotlinEmbeddableRootPackage.$it")
        }
    }
}

val proguard = tasks.register<CacheableProguardTask>("proguard") {
    dependsOn(relocatedJar)
    configuration("dependencies-maven.pro")

    injars(mapOf("filter" to "!META-INF/versions/**,!kotlinx/coroutines/debug/**"), relocatedJar.get().outputs.files)

    outjars(layout.buildDirectory.file(jarBaseName.map { "libs/$it-$version-after-proguard.jar" }))

    javaLauncher.set(project.getToolchainLauncherFor(JdkMajorVersion.JDK_1_8))

    libraryjars(mapOf("filter" to "!META-INF/versions/**"), proguardLibraryJars)
    libraryjars(
        files(
            javaLauncher.map {
                firstFromJavaHomeThatExists(
                    "jre/lib/rt.jar",
                    "../Classes/classes.jar",
                    jdkHome = it.metadata.installationPath.asFile
                )!!
            },
            javaLauncher.map {
                firstFromJavaHomeThatExists(
                    "jre/lib/jsse.jar",
                    "../Classes/jsse.jar",
                    jdkHome = it.metadata.installationPath.asFile
                )!!
            },
            javaLauncher.map {
                Jvm.forHome(it.metadata.installationPath.asFile).toolsJar!!
            }
        )
    )
}

val resultJar = tasks.register<Jar>("resultJar") {
    val pack = if (kotlinBuildProperties.proguard) proguard else relocatedJar
    dependsOn(pack)
    setupPublicJar(jarBaseName)
    from {
        zipTree(pack.map { it.singleOutputFile(layout) })
    }
}


setPublishableArtifact(resultJar)
