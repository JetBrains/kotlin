/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.web.npm.shared

import org.gradle.api.DefaultTask
import org.gradle.api.file.Directory
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileTree
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.*
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import org.gradle.work.NormalizeLineEndings
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.ExperimentalNodeJsToolchainDsl
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsRequest
import org.jetbrains.kotlin.gradle.internal.execWithProgress
import org.jetbrains.kotlin.gradle.internal.newBuildOpLogger
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.diagnostics.UsesKotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.targets.js.npm.LockCopyTask
import org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain.UsesNodeJsToolchainService
import org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain.findBundledNpmCliFile
import org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain.isNodeJsToolchainDisabled
import org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain.isWindows
import java.io.File
import javax.inject.Inject

/**
 * Installs the npm dependencies of KMP projects in the current build.
 */
@ExperimentalKotlinGradlePluginApi
@OptIn(ExperimentalNodeJsToolchainDsl::class)
@DisableCachingByDefault(because = "node_modules is large and contains symbolic links, so caching it is not beneficial")
abstract class KotlinInstallNpmDependenciesTask
@Inject
internal constructor(
    private val objects: ObjectFactory,
    private val execOperations: ExecOperations,
) : DefaultTask(), UsesNodeJsToolchainService, UsesKotlinToolingDiagnostics {

    /**
     * The shared npm project assembled by [KotlinSetupSharedNpmProjectTask].
     * The dependencies are installed into it.
     *
     * Not tracked as a whole: it contains `node_modules`, which is too large to fingerprint.
     * Only its [packageJsonFiles] are tracked as inputs.
     */
    @get:Internal
    abstract val sharedNpmProjectDirectory: DirectoryProperty

    /** The `package.json` files of [sharedNpmProjectDirectory], see [KotlinSetupSharedNpmProjectTask.packageJsonFiles]. */
    @get:InputFiles
    @get:NormalizeLineEndings
    @get:PathSensitive(PathSensitivity.RELATIVE)
    internal val packageJsonFiles: FileTree
        get() = sharedNpmProjectDirectory.sharedNpmProjectPackageJsonFiles()

    /**
     * The stored `package-lock.json` to install the dependencies from.
     * It is used only when the file exists.
     */
    @get:InputFiles
    @get:Optional
    @get:NormalizeLineEndings
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val storedLockFile: RegularFileProperty

    /** Additional arguments for `npm install`. */
    @get:Input
    abstract val args: ListProperty<String>

    /** Whether npm lifecycle scripts of the dependencies must not be run. */
    @get:Input
    abstract val ignoreScripts: Property<Boolean>

    @get:Nested
    internal abstract val nodeJsRequest: Property<NodeJsRequest>

    @get:Internal
    internal abstract val offline: Property<Boolean>

    /**
     * The `package-lock.json` npm writes for the installed packages.
     *
     * Tracked instead of `node_modules`, because it changes whenever the installed packages change.
     *
     * Declared as `RegularFileProperty`, not as `Provider<RegularFile>`: Gradle attaches the task as the producer
     * only to output properties of a `Property` type, so only then the providers derived from it carry the dependency on this task.
     * Its value cannot be changed.
     */
    @get:OutputFile
    val lockFileOutput: RegularFileProperty = objects.fileProperty()
        .value(sharedNpmProjectDirectory.file(LockCopyTask.PACKAGE_LOCK))
        .apply { disallowChanges() }

    /** The installed `node_modules` directory. */
    @get:Internal
    val nodeModulesDirectory: Provider<Directory>
        get() = sharedNpmProjectDirectory.dir(NODE_MODULES)

    init {
        // node_modules is not a tracked output, so Gradle cannot notice that it was deleted.
        outputs.upToDateWhen { nodeModulesDirectory.get().asFile.isDirectory }
    }

    @TaskAction
    protected fun install() {
        val toolchainService = nodeJsToolchainService.get()
        if (toolchainService.isNodeJsToolchainDisabled()) {
            reportDiagnostic(KotlinToolingDiagnostics.SharedNpmProjectNodeJsToolchainDisabled(path))
            return
        }

        val sharedNpmProjectDirectory = sharedNpmProjectDirectory.get().asFile

        // Restore lock file, to prevent re-using modified one from the previous task run
        if (storedLockFile.isPresent && storedLockFile.get().asFile.exists()) {
            storedLockFile.get().asFile.copyTo(lockFileOutput.get().asFile, overwrite = true)
        }

        val nodeJs = toolchainService.request(nodeJsRequest.get()).get()
        val npmCli = nodeJs.findBundledNpmCliFile()

        val npmCommand = if (npmCli != null) {
            val executable = nodeJs.executable.get()
            NpmCommand(executable, listOf(npmCli.absolutePath), File(executable).parentFile)
        } else {
            NpmCommand(if (nodeJs.platform.get().isWindows) "npm.cmd" else "npm", emptyList(), null)
        }

        execWithProgress(objects.newBuildOpLogger(), "npm install in $sharedNpmProjectDirectory", execOps = execOperations) { execSpec ->
            execSpec.executable = npmCommand.executable
            execSpec.args = buildList {
                addAll(npmCommand.cliArgs)
                add("install")
                addAll(args.get())
                if (logger.isDebugEnabled) add("--verbose")
                if (ignoreScripts.get()) add("--ignore-scripts")
                if (offline.get()) add("--offline")
            }
            npmCommand.nodeBinDir?.let { nodeBinDir ->
                val path = execSpec.environment["PATH"] ?: System.getenv("PATH")
                execSpec.environment["PATH"] = listOfNotNull(nodeBinDir.absolutePath, path).joinToString(File.pathSeparator)
            }
            execSpec.workingDir = sharedNpmProjectDirectory
        }

        // npm does not create node_modules when there is nothing to install,
        // but the task is only up to date when node_modules exists.
        nodeModulesDirectory.get().asFile.mkdirs()
    }

    private data class NpmCommand(
        val executable: String,
        val cliArgs: List<String>,
        val nodeBinDir: File?,
    )
}

private const val NODE_MODULES = "node_modules"
