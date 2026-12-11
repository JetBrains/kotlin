import org.jetbrains.kotlin.build.foreign.registerForeignClassUsageTasks

plugins {
    id("common-configuration")
    id("ide-plugin-dependency-validation-convention")
    id("com.autonomousapps.dependency-analysis")
    `java-library`
    id("kotlin-git.gradle-build-conventions.foreign-class-usage-checker")
    id("analysis-api-artifact")
}

val analysisApiSurfaceDependencies: List<String> = CompilerModules.analysisApiSurfaceDependencies
val analysisApiSyntaxSurfaceDependencies: List<String> = CompilerModules.analysisApiSyntaxSurfaceDependencies
val analysisApiSurfaceModules: Array<String> = CompilerModules.analysisApiSurfaceModules

dependencies {
    api(project(":prepare:analysis-api:kotlin-analysis-api-syntax-surface"))
}

analysisApiArtifact {
    content {
        projects(analysisApiSurfaceDependencies - analysisApiSyntaxSurfaceDependencies.toSet())
        projects(analysisApiSurfaceModules)
    }

    validateClasspath(
        proguardConfiguration = file("analysis-api-surface.pro"),
        permittedDuplicatesFile = file("api/analysis-api-surface.permitted-duplicates"),
    )
}

registerForeignClassUsageTasks {
    classes.from(tasks.jar)
    classpath.from(configurations.runtimeClasspath)
    missingClasspathEntriesOutputFile = file("api/analysis-api-surface.classpath-issues")
}
