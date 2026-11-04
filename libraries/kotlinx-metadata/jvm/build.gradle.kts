import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

description = "Kotlin JVM metadata manipulation library"
group = "org.jetbrains.kotlin"

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("org.jetbrains.kotlinx.binary-compatibility-validator")
    id("org.jetbrains.dokka")
}


sourceSets {
    "main" { projectDefault() }
    "test" { projectDefault() }
}

val embedded = configurations.embedded.get()
embedded.isTransitive = false
configurations.compileOnly.get().extendsFrom(embedded)
configurations.testApi.get().extendsFrom(embedded)

val proguardLibraryJars = configurations.create("proguardLibraryJars") {
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
    }
}

dependencies {
    api(kotlinStdlib())
    embedded(project(":kotlin-metadata"))
    embedded(project(":core:metadata"))
    embedded(project(":core:metadata.jvm"))
    embedded(protobufLite())
    testImplementation(kotlinTest("junit5"))
    testImplementation(libs.intellij.asm)
    testImplementation(commonDependency("org.jetbrains.kotlin:kotlin-reflect")) { isTransitive = false }

    proguardLibraryJars(kotlinStdlib())
}

kotlin {
    explicitApi()
    compilerOptions {
        freeCompilerArgs.add("-Xallow-kotlin-package")
    }

    tasks.named<KotlinCompile>("compileTestKotlin").configure {
        compilerOptions.freeCompilerArgs.addAll("-Xcompanion-blocks-and-extensions")
    }
}

projectTests {
    testTask()
}

publish()

val unshaded = tasks.register<Jar>("unshaded") {
    archiveClassifier.set("unshaded")
    from(mainSourceSet.output)
}
project.addArtifact("unshaded", unshaded, unshaded)

val relocatedJar = tasks.register<ShadowJar>("relocatedJar") {
    configurations = listOf(embedded)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    destinationDirectory.set(layout.buildDirectory.dir("libs"))
    archiveClassifier.set("shadow")

    from(mainSourceSet.output)
    exclude("**/*.proto")
    relocate("org.jetbrains.kotlin", "kotlin.metadata.internal")
}

val proguard = tasks.register<CacheableProguardTask>("proguard") {
    dependsOn(relocatedJar)

    injars(mapOf("filter" to "!META-INF/versions/**"), relocatedJar.get().outputs.files)
    outjars(fileFrom(base.libsDirectory.asFile.get(), "${base.archivesName.get()}-$version-proguard.jar"))

    javaLauncher.set(project.getToolchainLauncherFor(JdkMajorVersion.JDK_1_8))

    libraryjars(mapOf("filter" to "!META-INF/versions/**"), proguardLibraryJars)
    libraryjars(
        project.files(
            javaLauncher.map {
                firstFromJavaHomeThatExists(
                    "jre/lib/rt.jar",
                    "../Classes/classes.jar",
                    jdkHome = it.metadata.installationPath.asFile
                )!!
            }
        )
    )

    configuration("metadata.pro")
}

val resultJar = tasks.register<Jar>("resultJar") {
    val pack = if (kotlinBuildProperties.proguard) proguard else relocatedJar
    dependsOn(pack)
    setupPublicJar(base.archivesName.get())
    from {
        zipTree(pack.get().singleOutputFile(layout))
    }

    manifest {
        attributes("Automatic-Module-Name" to "kotlin.metadata.jvm")
    }
}

setPublishableArtifact(resultJar)

tasks.apiBuild {
    dependsOn(tasks.jar)
    inputJar.value(resultJar.flatMap { it.archiveFile })
}

apiValidation {
    ignoredPackages.add("kotlin.metadata.internal")
    nonPublicMarkers.add("kotlin.metadata.internal.IgnoreInApiDump")
}

dokka {
    dokkaGeneratorIsolation = ProcessIsolation {
        // enable support for kotlin package - required with K2 analysis
        systemProperties.put("org.jetbrains.dokka.analysis.allowKotlinPackage", "true")
    }

    dokkaPublications.html {
        outputDirectory.set(layout.buildDirectory.dir("dokka"))
        failOnWarning.set(true)
    }
    pluginsConfiguration.html {
        templatesDir.set(projectDir.resolve("dokka-templates"))
    }

    dokkaSourceSets.configureEach {
        includes.from(project.file("dokka/moduledoc.md").path)

        val kotlinMetadataSources = configurations.detachedConfiguration(dependencies.project(":kotlin-metadata")).apply {
            attributes {
                attribute(Category.CATEGORY_ATTRIBUTE, project.objects.named(Category.VERIFICATION))
                attribute(VerificationType.VERIFICATION_TYPE_ATTRIBUTE, project.objects.named(VerificationType.MAIN_SOURCES))
            }
            isTransitive = false
        }
        sourceRoots.from(kotlinMetadataSources)

        skipDeprecated.set(true)
        reportUndocumented.set(true)

        perPackageOption {
            matchingRegex.set("kotlin\\.metadata\\.internal(\$|\\.).*")
            suppress.set(true)
            reportUndocumented.set(false)
        }
    }
}

sourcesJar()

javadocJar()

jvmToolchains {
    targetBytecodeVersion = JdkMajorVersion.JDK_1_8
}
