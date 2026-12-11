import org.jetbrains.kotlin.build.foreign.registerForeignClassUsageTasks

plugins {
    id("common-configuration")
    id("ide-plugin-dependency-validation-convention")
    id("com.autonomousapps.dependency-analysis")
    `java-library`
    id("kotlin-git.gradle-build-conventions.foreign-class-usage-checker")
    id("analysis-api-artifact")
}

dependencies {
    api(project(":prepare:analysis-api:kotlin-analysis-api-surface"))

    // Used by NullableCaffeineCache
    api(libs.caffeine)

    // Used by KotlinOpenTelemetryProvider
    api(libs.opentelemetry.api)
}

analysisApiArtifact {
    content {
        project(":analysis:analysis-api-platform-interface")
    }

    validateClasspath(
        proguardConfiguration = file("analysis-api-platform-interface.pro"),
        permittedDuplicatesFile = file("api/analysis-api-platform-interface.permitted-duplicates"),
    )
}

registerForeignClassUsageTasks {
    classes.from(tasks.jar)
    classpath.from(configurations.runtimeClasspath)
    missingClasspathEntriesOutputFile = file("api/analysis-api-platform-interface.classpath-issues")
    collectUsages = true
}
