import gradle.addKgpGradleApiDependency
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmDefaultMode

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    id("org.jetbrains.kotlin.jvm")
    id("gradle-plugin-api-reference") apply false
}

configureKotlinCompileTasksGradleCompatibility()

tasks.compileKotlin {
    // Default methods are needed for '@JvmDefaultWithoutCompatibility' on 'KotlinVersionSetters'
    compilerOptions.jvmDefault = JvmDefaultMode.ENABLE
}

tasks.compileKotlin {
    dependsOn(":gradle:generators:gradle-compiler-types:generateGradleCompilerTypes")
}

kotlin.sourceSets.main {
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    generatedKotlin.srcDir("src/generated/kotlin")
}

dependencies {
    val coreDepsVersion = libs.versions.kotlin.`for`.gradle.plugins.compilation.get()
    compileOnly("org.jetbrains.kotlin:kotlin-stdlib:$coreDepsVersion")
    compileOnly(project(":compiler:build-tools:kotlin-build-tools-api"))
    compileOnly(project(":kotlin-gradle-plugin-annotations"))
    addKgpGradleApiDependency("compileOnly")
}

exposeSourcesForDocumentationEmbedding(setOf(kotlin.sourceSets.main.get()))
