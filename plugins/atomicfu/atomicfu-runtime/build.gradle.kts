import org.gradle.kotlin.dsl.support.serviceOf
import plugins.configureDefaultPublishing
import plugins.configureKotlinPomAttributes

description = "Runtime library for the Atomicfu compiler plugin"

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("multiplatform")
    `maven-publish`
    id("nodejs-configuration")
}

group = "org.jetbrains.kotlin"

val buildFeatures = serviceOf<BuildFeatures>()

kotlin {
    js {
        if (!buildFeatures.isolatedProjects.active.get()) {
            browser()
            nodejs()
        }
    }

    sourceSets {
        jsMain {
            dependencies {
                compileOnly(project(":kotlin-stdlib"))
            }
        }
    }
}

val emptyJavadocJar = tasks.register("emptyJavadocJar", Jar::class) {
    archiveClassifier.set("javadoc")
}
publishing {
    publications {
        val mavenPublication = register<MavenPublication>("maven") {
            // FIXME: Remove customized publication in KT-83065
            from(kotlin.js().components.single())
            configureKotlinPomAttributes(project, "Runtime library for the Atomicfu compiler plugin", packaging = "klib")
        }
        withType<MavenPublication> {
            artifact(emptyJavadocJar)
        }
        val mainCompilation = kotlin.js().compilations.getByName("main")
        configureSbom(
            target = "Maven",
            gradleConfigurations = setOf(
                mainCompilation.compileDependencyConfigurationName,
                mainCompilation.runtimeDependencyConfigurationName,
            ),
            publication = mavenPublication,
        )
    }
}
configureDefaultPublishing()
