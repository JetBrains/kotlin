/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.build.androidlint

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.problems.Problems
import org.gradle.api.provider.Property
import org.gradle.api.tasks.*
import org.gradle.jvm.toolchain.JavaLauncher
import org.gradle.process.ExecOperations
import org.gradle.work.NormalizeLineEndings
import java.io.File
import javax.inject.Inject

/**
 * Runs `com.android.tools.lint.Main` on a lint model generated from the Gradle source sets, see [LintModelWriter].
 */
abstract class BaseAndroidLintTask : DefaultTask() {
    @get:Inject
    protected abstract val execOperations: ExecOperations

    @get:Inject
    protected abstract val problems: Problems

    /** `com.android.tools.lint:lint-gradle` with its transitive dependencies. */
    @get:NormalizeLineEndings
    @get:Classpath
    abstract val lintClasspath: ConfigurableFileCollection

    /** Jars with additional lint checks (passed via `--lint-rule-jars`). */
    @get:NormalizeLineEndings
    @get:Classpath
    abstract val lintChecks: ConfigurableFileCollection

    @get:NormalizeLineEndings
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:NormalizeLineEndings
    @get:Classpath
    abstract val classOutputs: ConfigurableFileCollection

    @get:NormalizeLineEndings
    @get:Classpath
    abstract val compileClasspath: ConfigurableFileCollection

    @get:Internal
    abstract val projectDirectory: DirectoryProperty

    @get:Input
    abstract val javaSourceLevel: Property<String>

    @get:Nested
    abstract val javaLauncher: Property<JavaLauncher>

    @get:InputFile
    @get:Optional
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val configFile: RegularFileProperty

    @get:OutputDirectory
    abstract val modelDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val reportsDirectory: DirectoryProperty

    /** The baseline file lint should use (or create), if any. */
    protected abstract fun baselineFileOrNull(): File?

    /** Lint arguments specific to the task kind (exit code handling). */
    protected abstract fun additionalLintArguments(): List<String>

    /** Called right before lint starts. */
    protected open fun beforeLint() {}

    /** If `true`, a non-zero lint exit code fails the build. */
    @get:Internal
    protected abstract val failOnLintErrors: Boolean

    @TaskAction
    fun runLint() {
        beforeLint()

        val modelDir = modelDirectory.get().asFile
        modelDir.deleteRecursively()
        val launcher = javaLauncher.get()
        val config = configFile.orNull?.asFile ?: writeDefaultConfig(modelDir.resolveSibling("default-lint.xml"))
        val baseline = baselineFileOrNull()
        LintModelWriter.write(
            modelDirectory = modelDir,
            projectDirectory = projectDirectory.get().asFile,
            sourceDirectories = sources.files.toList(),
            classOutputDirectories = classOutputs.files.toList(),
            compileClasspath = compileClasspath.files.toList(),
            javaSourceLevel = javaSourceLevel.get(),
            baselineFile = baseline,
            lintConfigFile = config,
        )

        val reportsDir = reportsDirectory.get().asFile
        reportsDir.deleteRecursively()
        reportsDir.mkdirs()

        val lintArguments = buildList {
            addAll(
                listOf(
                    "--jdk-home", launcher.metadata.installationPath.asFile.absolutePath,
                    "--lint-model", modelDir.absolutePath,
                    // Entries are separated with ';' on all platforms
                    "--lint-rule-jars", this@BaseAndroidLintTask.lintChecks.files.joinToString(";") { it.absolutePath },
                    "--config", config.absolutePath,
                    "--xml", reportsDir.resolve("lint-results.xml").absolutePath,
                    "--html", reportsDir.resolve("lint-results.html").absolutePath,
                    "--text", "stdout",
                )
            )
            listOfNotNull(baseline?.absolutePath).flatMapTo(this) { listOf("--baseline", it) }
            addAll(this@BaseAndroidLintTask.additionalLintArguments())
        }

        val result = execOperations.javaexec {
            executable = launcher.executablePath.asFile.absolutePath
            classpath = lintClasspath
            mainClass.set("com.android.tools.lint.Main")
            maxHeapSize = "2g"
            workingDir = projectDirectory.get().asFile
            systemProperty("java.awt.headless", "true")
            args = lintArguments
            isIgnoreExitValue = true
        }

        if (failOnLintErrors && result.exitValue != 0) {
            val reportUri = reportsDir.resolve("lint-results.html").toURI()
            val updateBaselineTask = "${path.substringBeforeLast(':')}:updateAndroidLintBaseline"
            val problemId = problems.groups.verification.codeQuality.problemId("android-lint")
            if (result.exitValue == LINT_EXIT_CODE_ERRORS) {
                val message = "Android Lint found violations that are not listed in the baseline"
                throw problems.reporter.throwing(GradleException("$message. See the report: $reportUri"), problemId) {
                    contextualLabel(message)
                        .details("See the report: $reportUri")
                        .solution("Fix the violations reported by lint")
                        .solution("Run `./gradlew $updateBaselineTask` to accept the current violations as the baseline")
                }
            } else {
                val message = "Android Lint failed with exit code ${result.exitValue}"
                throw problems.reporter.throwing(GradleException("$message. See the lint output above."), problemId) {
                    contextualLabel(message)
                        .details("Lint did not complete the analysis. This is not a lint violation, so updating the baseline will not help.")
                        .solution("Check the lint output above and the report directory: $reportUri")
                }
            }
        }
    }

    private fun writeDefaultConfig(target: File): File {
        val resource = BaseAndroidLintTask::class.java.getResourceAsStream(DEFAULT_CONFIG_RESOURCE)
            ?: error("Default lint configuration $DEFAULT_CONFIG_RESOURCE is missing")
        resource.use { input -> target.outputStream().use { input.copyTo(it) } }
        return target
    }

    private companion object {
        const val DEFAULT_CONFIG_RESOURCE = "/android-lint/lint.xml"

        /** `LintCliFlags.ERRNO_ERRORS`: lint completed and found errors. */
        const val LINT_EXIT_CODE_ERRORS = 1
    }
}

/**
 * Checks the sources and fails if there are violations that are not listed in the baseline.
 */
@CacheableTask
abstract class AndroidLintTask : BaseAndroidLintTask() {
    @get:InputFile
    @get:Optional
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val baselineFile: RegularFileProperty

    override val failOnLintErrors: Boolean get() = true

    override fun baselineFileOrNull(): File? = baselineFile.orNull?.asFile?.takeIf { it.exists() }

    override fun additionalLintArguments(): List<String> = listOf("--exitcode")
}

/**
 * Re-generates the lint baseline from the current state of the sources.
 */
@UntrackedTask(because = "Writes the baseline into the source tree and has to run on every request")
abstract class UpdateAndroidLintBaselineTask : BaseAndroidLintTask() {
    @get:Internal
    abstract val baselineFile: RegularFileProperty

    override val failOnLintErrors: Boolean get() = false

    override fun beforeLint() {
        // Lint only creates a baseline if the file does not exist yet.
        baselineFile.get().asFile.delete()
    }

    override fun baselineFileOrNull(): File = baselineFile.get().asFile

    override fun additionalLintArguments(): List<String> = listOf("--continue-after-baseline-created")
}
