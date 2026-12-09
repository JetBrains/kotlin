import java.util.Properties

import org.gradle.api.attributes.Usage
import org.gradle.api.plugins.JavaPluginExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

// Publishes the information that the IDE plugin dependencies validator (`:tools:ide-plugin-dependencies-validator`,
// see KT-62510 and KTIJ-20529) needs from this project:
//
//  - `ideDependencyReportElements` carries the report written by `generateIdeDependencyReport`, which serializes the
//    compiler options (`apiVersion` and `freeCompilerArgs`) of every Kotlin/JVM compile task of this project;
//  - `ideDependencySourcesElements` carries the source directories of this project, scanned by the validator's
//    `run` task for `@OptIn` usages of experimental stdlib API.
//
// The validator resolves corresponding resolvable configurations in its own build script, so all data it needs
// from other projects is exchanged through configurations. This keeps the checks compatible with Gradle's project
// isolation, which forbids accessing other projects' models.
//
// The convention should be applied only to the projects that are used in the IntelliJ Kotlin Plugin and therefore
// must not use unstable Kotlin stdlib API (see `CompilerModules.projectsDependingOnStableStdlib`).

project.configureIdePluginDependencyValidationPublication()

fun Project.configureIdePluginDependencyValidationPublication() {
    val ideDependencyReportElements = configurations.consumable("ideDependencyReportElements") {
        attributes {
            attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage::class, "ide-dependency-report"))
        }
    }

    val ideDependencySourcesElements = configurations.consumable("ideDependencySourcesElements") {
        attributes {
            attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage::class, "ide-dependency-sources"))
        }
    }

    afterEvaluate {
        extensions.findByType(JavaPluginExtension::class.java)?.sourceSets?.forEach { sourceSet ->
            for (sourceDir in sourceSet.allSource.srcDirs) {
                artifacts.add(ideDependencySourcesElements.name, sourceDir)
            }
        }
    }

    val reportFile = layout.buildDirectory.file("ideDependencyReport/report.properties")

    val generateIdeDependencyReport = tasks.register("generateIdeDependencyReport") {
        group = "verification"
        description =
            "Serializes the compiler options of the project's compile tasks into a report consumed by the IDE plugin dependencies validator"

        // The eager iteration realizes the project's Kotlin/JVM compile tasks so the report covers all of them, even
        // though only this task itself is requested. The compiler options are still captured as providers and
        // evaluated lazily, reflecting their final values.
        val compileTaskNames = mutableListOf<String>()
        for (compileTask in project.tasks.withType<KotlinJvmCompile>()) {
            compileTaskNames.add(compileTask.name)
            inputs.property("${compileTask.name}.apiVersion", compileTask.compilerOptions.apiVersion)
            inputs.property("${compileTask.name}.freeCompilerArgs", compileTask.compilerOptions.freeCompilerArgs)
        }

        outputs.file(reportFile)

        val projectPath = project.path
        doLast {
            val properties = Properties()
            properties.setProperty("project.path", projectPath)
            for (compileTaskName in compileTaskNames) {
                properties.setProperty("apiVersion.$compileTaskName", (inputs.properties.getValue("$compileTaskName.apiVersion") as KotlinVersion).version)
                val freeCompilerArgs = inputs.properties.getValue("$compileTaskName.freeCompilerArgs") as List<*>
                properties.setProperty("freeCompilerArgs.$compileTaskName.size", freeCompilerArgs.size.toString())
                for ((index, argument) in freeCompilerArgs.withIndex()) {
                    properties.setProperty("freeCompilerArgs.$compileTaskName.$index", argument.toString())
                }
            }
            val output = reportFile.get().asFile
            output.parentFile.mkdirs()
            output.outputStream().use { properties.store(it, null) }
        }
    }
    artifacts.add(ideDependencyReportElements.name, reportFile) { builtBy(generateIdeDependencyReport) }
}
