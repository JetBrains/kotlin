/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.api.JavaVersion
import org.gradle.api.logging.LogLevel
import org.gradle.testkit.runner.BuildResult
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.build.report.metrics.BuildAttribute
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.gradle.report.BuildReportType
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.gradle.util.checkedReplace
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.appendText
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.moveTo
import kotlin.io.path.outputStream
import kotlin.io.path.writeText
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@DisplayName("KT-90678: module path of a compilation with module-info.java")
@MustRunOnChangesInGradle
@JvmGradlePluginTests
@JdkVersions(versions = [JavaVersion.VERSION_17])
class JpmsModulePathIT : KGPBaseTest() {

    override val defaultBuildOptions: BuildOptions
        get() = super.defaultBuildOptions.copy(compilerArgumentsLogLevel = "warning")

    @DisplayName("Modules are passed with -Xmodule-path, and all dependencies with -classpath")
    @GradleWithJdkTest
    fun modulesOnModulePath(gradleVersion: GradleVersion, providedJdk: JdkVersions.ProvidedJdk) {
        jpmsProject(gradleVersion, providedJdk) {
            build(":application:assemble") {
                val args = compileKotlinArguments()
                assertEquals(
                    listOf("kotlin-stdlib-${buildOptions.kotlinVersion}.jar", "list.jar", "utilities.jar"),
                    args.javaModulePath.fileNames().sorted(),
                )
                assertClasspathUnchanged(args)
            }
        }
    }

    @DisplayName("No module path is passed when inferModulePath is disabled")
    @GradleWithJdkTest
    fun inferModulePathDisabled(gradleVersion: GradleVersion, providedJdk: JdkVersions.ProvidedJdk) {
        jpmsProject(gradleVersion, providedJdk) {
            subProject("application").buildGradleKts.appendText(
                """
                |
                |tasks.compileJava { modularity.inferModulePath.set(false) }
                """.trimMargin()
            )
            build(":application:compileKotlin") {
                val args = compileKotlinArguments()
                assertNull(args.javaModulePath)
                assertClasspathUnchanged(args)
            }
        }
    }

    @DisplayName("compileKotlin is rebuilt non-incrementally when the module path changes")
    @GradleWithJdkTest
    fun modulePathChanged(gradleVersion: GradleVersion, providedJdk: JdkVersions.ProvidedJdk) {
        jpmsProject(gradleVersion, providedJdk) {
            val buildScript = subProject("application").buildGradleKts
            buildScript.appendText(
                """
                |
                |tasks.compileJava { modularity.inferModulePath.set(false) }
                """.trimMargin()
            )
            val buildOptions = buildOptions.copy(buildReport = listOf(BuildReportType.FILE))
            build(":application:compileKotlin", buildOptions = buildOptions) {
                assertNull(compileKotlinArguments().javaModulePath)
            }
            buildScript.modify { it.checkedReplace("inferModulePath.set(false)", "inferModulePath.set(true)") }
            build(":application:compileKotlin", buildOptions = buildOptions) {
                assertEquals(
                    listOf("kotlin-stdlib-${buildOptions.kotlinVersion}.jar", "list.jar", "utilities.jar"),
                    compileKotlinArguments().javaModulePath.fileNames().sorted(),
                )
                assertNonIncrementalCompilationInBuildReport(BuildAttribute.UNKNOWN_CHANGES_IN_GRADLE_INPUTS)
            }
        }
    }

    @DisplayName("No module path is passed with module-info.java below a Java source root")
    @GradleWithJdkTest
    fun moduleInfoBelowSourceRoot(gradleVersion: GradleVersion, providedJdk: JdkVersions.ProvidedJdk) {
        jpmsProject(gradleVersion, providedJdk) {
            val javaSources = subProject("application").javaSourcesDir()
            javaSources.resolve("module-info.java").moveTo(javaSources.resolve("org/gradle/sample/app/module-info.java"))
            build(":application:compileKotlin") {
                assertNull(compileKotlinArguments().javaModulePath)
            }
        }
    }

    @DisplayName("Modules are passed when module-info.java is excluded from compileJava, as in JavaCompile")
    @GradleWithJdkTest
    fun moduleInfoExcludedFromCompileJava(gradleVersion: GradleVersion, providedJdk: JdkVersions.ProvidedJdk) {
        jpmsProject(gradleVersion, providedJdk) {
            subProject("application").buildGradleKts.appendText(
                """
                |
                |tasks.compileJava { exclude("module-info.java") }
                """.trimMargin()
            )
            val modulePath = listOf("kotlin-stdlib-${buildOptions.kotlinVersion}.jar", "list.jar", "utilities.jar")
            build(":application:compileKotlin") {
                assertEquals(modulePath, compileKotlinArguments().javaModulePath.fileNames().sorted())
            }
            build(":application:compileJava", buildOptions = buildOptions.copy(logLevel = LogLevel.DEBUG)) {
                assertEquals(modulePath, javacModulePath().fileNames().sorted())
            }
        }
    }

    @DisplayName("A Java source directory generated by a task leaves the module path as it is")
    @GradleWithJdkTest
    fun generatedJavaSourceDirectory(gradleVersion: GradleVersion, providedJdk: JdkVersions.ProvidedJdk) {
        jpmsProject(gradleVersion, providedJdk) {
            subProject("application").buildGradleKts.appendText(
                """
                |
                |abstract class GenerateJava : DefaultTask() {
                |    @get:OutputDirectory
                |    abstract val outputDirectory: DirectoryProperty
                |
                |    @TaskAction
                |    fun generate() {
                |        outputDirectory.get().asFile.mkdirs()
                |    }
                |}
                |
                |val generateJava = tasks.register<GenerateJava>("generateJava") {
                |    outputDirectory.set(layout.buildDirectory.dir("generated"))
                |}
                |
                |sourceSets.main { java.srcDir(generateJava.flatMap { it.outputDirectory }) }
                """.trimMargin()
            )
            build(":application:compileKotlin") {
                assertTasksExecuted(":application:generateJava")
                assertEquals(
                    listOf("kotlin-stdlib-${buildOptions.kotlinVersion}.jar", "list.jar", "utilities.jar"),
                    compileKotlinArguments().javaModulePath.fileNames().sorted(),
                )
            }
        }
    }

    @DisplayName("No dependency is added to compileKotlin when a Java source directory is generated after it")
    @GradleWithJdkTest
    fun javaSourcesGeneratedAfterCompileKotlin(gradleVersion: GradleVersion, providedJdk: JdkVersions.ProvidedJdk) {
        jpmsProject(gradleVersion, providedJdk) {
            subProject("application").buildGradleKts.appendText(
                """
                |
                |val generateJava = tasks.register("generateJava") {
                |    dependsOn(tasks.compileKotlin)
                |    val outputDirectory = layout.buildDirectory.dir("generated")
                |    outputs.dir(outputDirectory)
                |    doLast { outputDirectory.get().asFile.mkdirs() }
                |}
                |
                |sourceSets.main { java.srcDir(generateJava) }
                |tasks.compileKotlin { setSource(files("src/main/kotlin", "src/main/java")) }
                """.trimMargin()
            )
            build(":application:compileJava") {
                assertTasksExecuted(":application:compileKotlin", ":application:generateJava")
                assertEquals(
                    listOf("kotlin-stdlib-${buildOptions.kotlinVersion}.jar", "list.jar", "utilities.jar"),
                    compileKotlinArguments().javaModulePath.fileNames().sorted(),
                )
            }
        }
    }

    @DisplayName("No module path is passed when kotlinc compiles an unnamed module")
    @GradleWithJdkTest
    fun kotlinUnnamedModule(gradleVersion: GradleVersion, providedJdk: JdkVersions.ProvidedJdk) {
        jpmsProject(gradleVersion, providedJdk) {
            subProject("application").buildGradleKts.appendText(
                """
                |
                |tasks.compileKotlin { setSource(files("src/main/kotlin")) }
                """.trimMargin()
            )
            build(":application:compileKotlin") {
                assertNull(compileKotlinArguments().javaModulePath)
            }
        }
    }

    @DisplayName("Modules are passed when javaPackagePrefix is set, since kotlinc still compiles a named module")
    @GradleWithJdkTest
    fun javaPackagePrefix(gradleVersion: GradleVersion, providedJdk: JdkVersions.ProvidedJdk) {
        jpmsProject(gradleVersion, providedJdk) {
            subProject("application").buildGradleKts.appendText(
                """
                |
                |tasks.compileKotlin { javaPackagePrefix = "org.gradle.sample.app" }
                """.trimMargin()
            )
            build(":application:compileKotlin") {
                assertEquals(
                    listOf("kotlin-stdlib-${buildOptions.kotlinVersion}.jar", "list.jar", "utilities.jar"),
                    compileKotlinArguments().javaModulePath.fileNames().sorted(),
                )
            }
        }
    }

    @DisplayName("A module is passed when a plain jar earlier on the classpath has its module name")
    @GradleWithJdkTest
    fun plainJarWithModuleName(gradleVersion: GradleVersion, providedJdk: JdkVersions.ProvidedJdk) {
        jpmsProject(gradleVersion, providedJdk) {
            val application = subProject("application")
            val plainJar = application.projectPath.resolve("libs/org.gradle.sample.utilities.jar")
            plainJar.parent.createDirectories()
            ZipOutputStream(plainJar.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("plain/Plain.txt"))
                zip.closeEntry()
            }
            application.buildGradleKts.modify {
                it.replace(
                    "implementation(project(\":utilities\"))",
                    "implementation(files(\"libs/org.gradle.sample.utilities.jar\"))\n    implementation(project(\":utilities\"))",
                )
            }
            // Greeting.kt calls StringUtils, so kotlinc has to resolve the utilities module as javac does
            build(":application:compileKotlin") {
                val args = compileKotlinArguments()
                val classpath = args.classpath.fileNames()
                val plainJar = classpath.indexOf("org.gradle.sample.utilities.jar")
                assertTrue(plainJar >= 0 && plainJar < classpath.indexOf("utilities.jar"), "$classpath")
                assertEquals(
                    listOf("kotlin-stdlib-${buildOptions.kotlinVersion}.jar", "list.jar", "utilities.jar"),
                    args.javaModulePath.fileNames().sorted(),
                )
            }
        }
    }

    @DisplayName("No module path is passed without module-info.java")
    @GradleWithJdkTest
    fun noModuleInfo(gradleVersion: GradleVersion, providedJdk: JdkVersions.ProvidedJdk) {
        jpmsProject(gradleVersion, providedJdk) {
            subProject("application").javaSourcesDir().resolve("module-info.java").deleteExisting()
            build(":application:compileKotlin") {
                val args = compileKotlinArguments()
                assertNull(args.javaModulePath)
                assertClasspathUnchanged(args)
            }
        }
    }

    @DisplayName("A module path in freeCompilerArgs is the only one passed")
    @GradleWithJdkTest
    fun modulePathInFreeCompilerArgs(gradleVersion: GradleVersion, providedJdk: JdkVersions.ProvidedJdk) {
        jpmsProject(gradleVersion, providedJdk) {
            subProject("application").buildGradleKts.appendText(
                """
                |
                |kotlin.compilerOptions.freeCompilerArgs.addAll(
                |    configurations.compileClasspath.map { listOf("-Xmodule-path=" + it.asPath) }
                |)
                """.trimMargin()
            )
            build(":application:assemble") {
                val modulePathArguments = argumentsStartingWith(":application:compileKotlin", "-Xmodule-path")
                assertEquals(1, modulePathArguments.size, "-Xmodule-path arguments: $modulePathArguments")
                // annotations-13.0.jar is not a module, so only the module path in freeCompilerArgs includes it
                assertEquals(
                    listOf("annotations-13.0.jar", "kotlin-stdlib-${buildOptions.kotlinVersion}.jar", "list.jar", "utilities.jar"),
                    modulePathArguments.single().substringAfter("=").fileNames().sorted(),
                )
                assertClasspathUnchanged(compileKotlinArguments())
            }
        }
    }

    @DisplayName("No module path is inferred with a classpath in freeCompilerArgs")
    @GradleWithJdkTest
    fun classpathInFreeCompilerArgs(gradleVersion: GradleVersion, providedJdk: JdkVersions.ProvidedJdk) {
        jpmsProject(gradleVersion, providedJdk) {
            subProject("application").buildGradleKts.appendText(
                """
                |
                |kotlin.compilerOptions.freeCompilerArgs.addAll(
                |    configurations.compileClasspath.map { listOf("-classpath=" + it.asPath) }
                |)
                """.trimMargin()
            )
            build(":application:compileKotlin") {
                assertEquals(emptyList(), argumentsStartingWith(":application:compileKotlin", "-Xmodule-path"))
            }
        }
    }

    @DisplayName("The same module path is passed to kapt stub generation")
    @GradleWithJdkTest
    fun kaptStubs(gradleVersion: GradleVersion, providedJdk: JdkVersions.ProvidedJdk) {
        jpmsProject(gradleVersion, providedJdk) {
            subProject("application").buildGradleKts.modify {
                it.replace("id(\"org.jetbrains.kotlin.jvm\")", "id(\"org.jetbrains.kotlin.jvm\")\n    id(\"org.jetbrains.kotlin.kapt\")")
            }
            build(":application:kaptGenerateStubsKotlin") {
                val modulePath = argumentsStartingWith(":application:kaptGenerateStubsKotlin", "-Xmodule-path").single()
                assertEquals(
                    listOf("kotlin-stdlib-${buildOptions.kotlinVersion}.jar", "list.jar", "utilities.jar"),
                    modulePath.substringAfter("=").fileNames().sorted(),
                )
            }
        }
    }

    private fun jpmsProject(
        gradleVersion: GradleVersion,
        providedJdk: JdkVersions.ProvidedJdk,
        test: TestProject.() -> Unit,
    ) = project("jpmsProject", gradleVersion, buildJdk = providedJdk.location) {
        val application = subProject("application")
        application.javaSourcesDir().resolve("module-info.java").modify {
            it.replace("requires org.gradle.sample.utilities;", "requires org.gradle.sample.utilities;\n    requires kotlin.stdlib;")
        }
        application.kotlinSourcesDir().resolve("org/gradle/sample/app").createDirectories().resolve("Greeting.kt").writeText(
            """
            |package org.gradle.sample.app
            |
            |import org.gradle.sample.utilities.StringUtils
            |
            |fun greeting(): String = StringUtils.join(StringUtils.split("Hello, modules"))
            """.trimMargin()
        )
        test()
    }

    @Suppress("DEPRECATION")
    private fun BuildResult.compileKotlinArguments(): K2JVMCompilerArguments =
        extractTaskCompilerArguments<K2JVMCompilerArguments>(":application:compileKotlin")

    private fun BuildResult.javacModulePath(): String? {
        val arguments = extractJavacArguments(output).single()
        return arguments.indexOf("--module-path").takeIf { it >= 0 }?.let { arguments[it + 1] }
    }

    private fun BuildResult.argumentsStartingWith(taskPath: String, prefix: String): List<String> =
        extractTaskCompilerArguments(taskPath).split(" ").filter { it.startsWith(prefix) }

    private fun TestProject.assertClasspathUnchanged(args: K2JVMCompilerArguments) {
        assertEquals(
            listOf("annotations-13.0.jar", "kotlin-stdlib-${buildOptions.kotlinVersion}.jar", "list.jar", "utilities.jar"),
            args.classpath.fileNames().sorted(),
        )
    }

    private fun String?.fileNames(): List<String> =
        orEmpty().split(File.pathSeparator).filter { it.isNotEmpty() }.map { File(it).name }
}
