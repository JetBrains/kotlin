import org.jetbrains.kotlin.gradle.dsl.JsModuleKind
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrLink

plugins {
    kotlin("multiplatform")
}

repositories {
    mavenCentral()
    mavenLocal()
}

kotlin {
    js {
        binaries.executable()
        browser {

        }
    }
}

tasks.withType(KotlinJsIrLink::class.java) {
    this.compilerOptions.freeCompilerArgs.add("-Xir-per-file")
    this.compilerOptions.moduleKind.set(JsModuleKind.MODULE_ES)
}

private fun registerExecTask(name: String, bundleTaskName: String) {
    tasks.register<Exec>(name) {
        val bundle = tasks.named<org.jetbrains.kotlin.gradle.targets.js.webpack.KotlinWebpack>(bundleTaskName)
            .flatMap { it.mainOutputFile }
        dependsOn(bundleTaskName, "kotlinNodeJsSetup")
        executable(project.the<org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec>().executable.get())
        argumentProviders.add(CommandLineArgumentProvider { listOf(bundle.get().asFile.absolutePath) })
    }
}

registerExecTask("runDevelopmentBundle", "jsBrowserDevelopmentWebpack")
registerExecTask("runProductionBundle", "jsBrowserProductionWebpack")
