import java.util.Properties

import org.gradle.api.attributes.Category
import org.gradle.api.attributes.Usage
import org.gradle.api.plugins.JavaPluginExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

// Publish compiler options and source roots to the IDE dependency validator through configurations, avoiding
// cross-project model access under Isolated Projects. Apply only to projects used by the IntelliJ Kotlin Plugin,
// which must not use unstable stdlib APIs.

project.configureIdePluginDependencyValidationPublication()

fun Project.configureIdePluginDependencyValidationPublication() {
    val ideDependencyReportElements = configurations.consumable("ideDependencyReportElements") {
        attributes {
            attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category::class, "ide-dependency-validation"))
            attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage::class, "ide-dependency-report"))
        }
    }

    val ideDependencySourcesElements = configurations.consumable("ideDependencySourcesElements") {
        attributes {
            attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category::class, "ide-dependency-validation"))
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

        // Realize all Kotlin/JVM compile tasks now, but capture their compiler options lazily.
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
                @Suppress("DEPRECATION")
                val apiVersion = inputs.properties.getValue("$compileTaskName.apiVersion") as
                        org.jetbrains.kotlin.gradle.dsl.KotlinVersion
                properties.setProperty("apiVersion.$compileTaskName", apiVersion.version)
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
