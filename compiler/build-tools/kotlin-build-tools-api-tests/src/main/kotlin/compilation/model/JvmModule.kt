/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests.compilation.model

import org.jetbrains.kotlin.buildtools.api.*
import org.jetbrains.kotlin.buildtools.api.BaseIncrementalCompilationConfiguration.Companion.FORCE_RECOMPILATION
import org.jetbrains.kotlin.buildtools.api.BaseIncrementalCompilationConfiguration.Companion.MODULE_BUILD_DIR
import org.jetbrains.kotlin.buildtools.api.BaseIncrementalCompilationConfiguration.Companion.ROOT_PROJECT_DIR
import org.jetbrains.kotlin.buildtools.api.arguments.JvmCompilerArguments.Companion.CLASSPATH
import org.jetbrains.kotlin.buildtools.api.arguments.JvmCompilerArguments.Companion.JDK_HOME
import org.jetbrains.kotlin.buildtools.api.arguments.JvmCompilerArguments.Companion.MODULE_NAME
import org.jetbrains.kotlin.buildtools.api.arguments.JvmCompilerArguments.Companion.NO_REFLECT
import org.jetbrains.kotlin.buildtools.api.arguments.JvmCompilerArguments.Companion.NO_STDLIB
import org.jetbrains.kotlin.buildtools.api.jvm.JvmPlatformToolchain.Companion.jvm
import org.jetbrains.kotlin.buildtools.api.jvm.JvmSnapshotBasedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.jvm.classpathSnapshottingOperation
import org.jetbrains.kotlin.buildtools.api.jvm.jvmCompilationOperation
import org.jetbrains.kotlin.buildtools.api.jvm.operations.JvmClasspathSnapshottingOperation
import org.jetbrains.kotlin.buildtools.api.jvm.operations.JvmClasspathSnapshottingOperation.Companion.PARSE_INLINED_LOCAL_CLASSES
import org.jetbrains.kotlin.buildtools.api.jvm.operations.JvmCompilationOperation
import org.jetbrains.kotlin.buildtools.api.jvm.operations.snapshotBasedIcConfiguration
import org.jetbrains.kotlin.buildtools.tests.assumeIncrementalCompilationIsSupported
import java.io.File
import java.io.StringWriter
import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.nio.file.Paths
import java.util.Locale
import javax.tools.Diagnostic
import javax.tools.DiagnosticCollector
import javax.tools.JavaFileObject
import javax.tools.ToolProvider
import kotlin.io.path.createParentDirectories
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.name
import kotlin.io.path.pathString
import kotlin.io.path.readText
import kotlin.io.path.walk
import kotlin.reflect.KClass

data class JvmModuleCacheKey(
    val moduleClass: KClass<*>,
    val moduleName: String,
    val dependencies: List<DependencyScenarioDslCacheKey>,
    val compilationArguments: (JvmCompilationOperation.Builder) -> Unit,
    val compileJavaSources: Boolean,
) : DependencyScenarioDslCacheKey

class JvmModule(
    private val kotlinToolchain: KotlinToolchains,
    val buildSession: KotlinToolchains.BuildSession,
    project: JvmProject,
    moduleName: String,
    moduleDirectory: Path,
    dependencies: List<Dependency>,
    defaultStrategyConfig: ExecutionPolicy,
    private val snapshotConfig: SnapshotConfig,
    moduleCompilationConfigAction: (JvmCompilationOperation.Builder) -> Unit = {},
    private val stdlibLocation: List<Path>,
    val compileJavaSources: Boolean = false,
) : AbstractModule<JvmCompilationOperation, JvmCompilationOperation.Builder, JvmSnapshotBasedIncrementalCompilationConfiguration.Builder>(
    project,
    moduleName,
    moduleDirectory,
    dependencies,
    defaultStrategyConfig,
    moduleCompilationConfigAction,
) {
    override val scenarioDslCacheKey: DependencyScenarioDslCacheKey =
        JvmModuleCacheKey(
            this::class,
            moduleName,
            dependencies.map { it.scenarioDslCacheKey },
            moduleCompilationConfigAction,
            compileJavaSources,
        )


    /**
     * It won't be a problem to cache [dependencyFiles] and [compileClasspath] currently,
     * but we might add tests where dependencies change between compilations
     */
    private val dependencyFiles: List<Path>
        get() = dependencies.map { it.location }.plus(stdlibLocation)
    val compileClasspath: List<Path>
        get() = dependencyFiles

    override fun compileImpl(
        strategyConfig: ExecutionPolicy,
        compilationConfigAction: (JvmCompilationOperation.Builder) -> Unit,
        compilationAction: (JvmCompilationOperation) -> Unit,
        kotlinLogger: TestKotlinLogger
    ): CompilationResult {
        val allowedExtensions = setOf("kt", "kts", "java", "greet")

        var configuredJdkHome: Path? = null
        val compilationOperation = kotlinToolchain.jvm.jvmCompilationOperation(
            sourcesDirectory.walk()
                .filter { path -> path.pathString.run { allowedExtensions.any { endsWith(".$it") } } }
                .toList(),
            outputDirectory
        ) {
            moduleCompilationConfigAction(this) // apply module-wide configuration
            compilationConfigAction(this) // apply any overrides for this compilation only
            this.compilerArguments[NO_REFLECT] = true
            this.compilerArguments[NO_STDLIB] = true
            this.compilerArguments[CLASSPATH] = compileClasspath
            configuredJdkHome = compilerArguments[JDK_HOME]
            when (compilerArguments[MODULE_NAME]) {
                null -> compilerArguments[MODULE_NAME] = moduleName
                EXPLICIT_NULL_MODULE_NAME_MARKER -> compilerArguments[MODULE_NAME] = null
                else -> {}
            }
        }

        val kotlinCompilationResult = compilationOperation.let {
            compilationAction(it)
            val result = buildSession.executeOperation(it, strategyConfig, kotlinLogger)
            if (compileJavaSources && result == CompilationResult.COMPILATION_SUCCESS) {
                val javaFiles = sourcesDirectory.walk().filter { file -> file.extension == "java" }.map { file -> file.toFile() }.toList()
                if (javaFiles.isNotEmpty() && !compileJavaSourcesWithJavac(javaFiles, kotlinLogger)) {
                    return@let CompilationResult.COMPILATION_ERROR
                }
            }
            result
        }

        if (kotlinCompilationResult == CompilationResult.COMPILATION_SUCCESS) {
            compileModuleInfoWithJavac(configuredJdkHome, kotlinLogger)
        }
        return kotlinCompilationResult
    }

    private fun compileJavaSourcesWithJavac(javaFiles: List<File>, kotlinLogger: TestKotlinLogger): Boolean {
        val compiler = ToolProvider.getSystemJavaCompiler()
            ?: error("System Java compiler not found. Ensure running on a JDK.")
        val diagnosticCollector = DiagnosticCollector<JavaFileObject>()
        val classpathEntries = (compileClasspath.plusElement(outputDirectory)).joinToString(File.pathSeparator) { path -> path.pathString }
        val options = listOf("-d", outputDirectory.pathString, "-cp", classpathEntries, "-encoding", "UTF-8")

        val compilerOutput = StringWriter()
        val success = compiler.getStandardFileManager(diagnosticCollector, Locale.ENGLISH, StandardCharsets.UTF_8).use { fileManager ->
            val compilationUnits = fileManager.getJavaFileObjectsFromFiles(javaFiles)
            compiler.getTask(compilerOutput, fileManager, diagnosticCollector, options, null, compilationUnits).call()
                ?: error("The Java compiler returned no result for the module '$moduleName'")
        }

        for (diagnostic in diagnosticCollector.diagnostics) {
            val message = diagnostic.render()
            when (diagnostic.kind) {
                Diagnostic.Kind.ERROR -> kotlinLogger.error(message)
                Diagnostic.Kind.WARNING, Diagnostic.Kind.MANDATORY_WARNING -> kotlinLogger.warn(message)
                else -> kotlinLogger.info(message)
            }
        }
        val uncategorizedOutput = compilerOutput.toString()
        if (uncategorizedOutput.isNotBlank()) {
            kotlinLogger.info("javac: $uncategorizedOutput")
        }
        if (!success) {
            kotlinLogger.error("Java compilation of the module '$moduleName' failed, see the javac diagnostics above")
        }
        return success
    }

    /**
     * Compiles this module's `module-info.java` (if present) and only it into [outputDirectory] with the `javac` from the given JDK.
     *
     * Separated from [compileJavaSourcesWithJavac] because it's using a different JDK and JPMS specific arguments.
     */
    private fun compileModuleInfoWithJavac(configuredJdkHome: Path?, kotlinLogger: TestKotlinLogger) {
        val moduleInfoFile = sourcesDirectory.walk().firstOrNull { it.name == "module-info.java" } ?: return
        val jdkHome = configuredJdkHome ?: Paths.get(System.getProperty("java.home"))
        val jpmsModuleName = parseJavaModuleName(moduleInfoFile)
            ?: error("Could not determine the JPMS module name declared in '$moduleInfoFile'")
        val javac = sequenceOf("bin/javac", "bin/javac.exe").map { jdkHome.resolve(it) }.firstOrNull { it.exists() }
            ?: error("Could not find 'javac' under JDK home '$jdkHome'")

        val command = buildList {
            add(javac.pathString)
            add("-d"); add(outputDirectory.pathString)
            if (compileClasspath.isNotEmpty()) {
                add("--module-path"); add(compileClasspath.joinToString(File.pathSeparator) { it.pathString })
            }
            add("--patch-module"); add("$jpmsModuleName=${outputDirectory.pathString}")
            add(moduleInfoFile.pathString)
        }
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        val javacOutput = process.inputStream.bufferedReader().use { it.readText() }
        if (process.waitFor() == 0) {
            if (javacOutput.isNotBlank()) kotlinLogger.info(javacOutput)
        } else {
            error("javac failed to compile '$moduleInfoFile' (module-info.class not produced):\n$javacOutput")
        }
    }

    // Matches `[open] module <qualified.name> {`. Test-data descriptors have no comments, so a simple scan is enough.
    private fun parseJavaModuleName(moduleInfoFile: Path): String? =
        Regex("""(?:^|\s)(?:open\s+)?module\s+([A-Za-z0-9_.]+)""").find(moduleInfoFile.readText())?.groupValues?.get(1)

    private fun generateClasspathSnapshot(dependency: Dependency): Path {
        val snapshotOperation = kotlinToolchain.jvm.classpathSnapshottingOperation(
            dependency.location
        ) {
            this[JvmClasspathSnapshottingOperation.GRANULARITY] = snapshotConfig.granularity
            this[PARSE_INLINED_LOCAL_CLASSES] = snapshotConfig.useInlineLambdaSnapshotting
        }
        val snapshot = buildSession.executeOperation(snapshotOperation)
        // see details in docs for `CachedClasspathSnapshotSerializer` for details why we can't use a fixed name
        val snapshotFile = icWorkingDir.resolve("dep-${snapshot.hashCode()}.snapshot")
        snapshotFile.createParentDirectories()
        snapshot.saveSnapshot(snapshotFile.toFile())
        return snapshotFile
    }

    override fun compileIncrementally(
        sourcesChanges: SourcesChanges,
        strategyConfig: ExecutionPolicy,
        forceOutput: LogLevel?,
        forceNonIncrementalCompilation: Boolean,
        compilationConfigAction: (JvmCompilationOperation.Builder) -> Unit,
        compilationAction: (JvmCompilationOperation) -> Unit,
        icOptionsConfigAction: (JvmSnapshotBasedIncrementalCompilationConfiguration.Builder) -> Unit,
        assertions: context(ModuleContext) CompilationOutcome.() -> Unit,
    ): CompilationResult {
        strategyConfig.assumeIncrementalCompilationIsSupported()
        return compileIncrementallyWithNoAssumptions(
            sourcesChanges,
            strategyConfig,
            forceOutput,
            forceNonIncrementalCompilation,
            compilationConfigAction,
            compilationAction,
            icOptionsConfigAction,
            assertions
        )
    }

    fun compileIncrementallyWithNoAssumptions(
        sourcesChanges: SourcesChanges,
        strategyConfig: ExecutionPolicy = defaultStrategyConfig,
        forceOutput: LogLevel? = null,
        forceNonIncrementalCompilation: Boolean = false,
        compilationConfigAction: (JvmCompilationOperation.Builder) -> Unit = {},
        compilationAction: (JvmCompilationOperation) -> Unit = {},
        icOptionsConfigAction: (JvmSnapshotBasedIncrementalCompilationConfiguration.Builder) -> Unit = {},
        assertions: context(Module<*, *, *>) CompilationOutcome.() -> Unit = {},
    ): CompilationResult {
        return compile(strategyConfig, forceOutput, { compilationOperation ->
            val snapshots = dependencies.map {
                generateClasspathSnapshot(it).toFile()
            }

            val snapshotIcConfig = compilationOperation.snapshotBasedIcConfiguration(
                icCachesDir,
                sourcesChanges,
                snapshots.map { it.toPath() }
            ) {
                this[MODULE_BUILD_DIR] = buildDirectory
                this[ROOT_PROJECT_DIR] = project.projectDirectory
                this[FORCE_RECOMPILATION] = forceNonIncrementalCompilation

                icOptionsConfigAction(this)
            }

            compilationOperation[JvmCompilationOperation.INCREMENTAL_COMPILATION] = snapshotIcConfig
            compilationConfigAction(compilationOperation)
        }, compilationAction, assertions)
    }

    override fun prepareExecutionProcessBuilder(
        mainClassFqn: String
    ): ProcessBuilder {
        val executionClasspath = "${compileClasspath.joinToString(File.pathSeparator)}${File.pathSeparator}${outputDirectory}"

        val builder = ProcessBuilder(
            javaExe.absolutePath, // it is possible to support jdk selection, but we don't need it yet
            "-cp", executionClasspath,
            mainClassFqn
        )
        builder.directory(outputDirectory.toFile())

        return builder
    }

    private companion object {
        private fun Diagnostic<out JavaFileObject>.render(): String {
            val position = source?.let { source -> "${source.name}:$lineNumber:$columnNumber: " } ?: ""
            return "javac: $position${getMessage(Locale.ENGLISH)}"
        }

        val javaExe: File
            get() {
                val javaHome = System.getProperty("java.home")
                return File(javaHome, "bin/java.exe").takeIf(File::exists)
                    ?: File(javaHome, "bin/java").takeIf(File::exists)
                    ?: error("Can't find 'java' executable in $javaHome")
            }
    }
}
