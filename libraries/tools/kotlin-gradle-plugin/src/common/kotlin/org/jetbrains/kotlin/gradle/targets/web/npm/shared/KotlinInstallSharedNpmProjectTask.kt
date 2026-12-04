/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.web.npm.shared

import org.gradle.api.DefaultTask
import org.gradle.api.file.Directory
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.file.RegularFile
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
import org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain.findBundledNpmCliFile
import org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain.isNodeJsToolchainDisabled
import org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain.isWindows
import org.jetbrains.kotlin.gradle.tasks.nodejs.UsesNodeJsToolchainService
import java.io.File
import javax.inject.Inject

/**
 * Installs the npm dependencies of the shared npm project,
 * assembled by [KotlinSetupSharedNpmProjectTask], into [installDirectory].
 *
 * Node.js and npm are provisioned by the Node.js toolchain service.
 *
 * The dependencies are installed with `npm install`, which writes `package-lock.json` to [installDirectory].
 * If [lockFile] exists, the versions it pins are kept, and only new or changed dependencies are resolved.
 */
@ExperimentalKotlinGradlePluginApi
@OptIn(ExperimentalNodeJsToolchainDsl::class)
@DisableCachingByDefault(because = "node_modules is large and contains symbolic links, so caching it is not beneficial")
abstract class KotlinInstallSharedNpmProjectTask
@Inject
internal constructor(
    private val objects: ObjectFactory,
    private val execOperations: ExecOperations,
    private val fileSystemOperations: FileSystemOperations,
) : DefaultTask(), UsesNodeJsToolchainService, UsesKotlinToolingDiagnostics {

    /**
     * The shared npm project assembled by [KotlinSetupSharedNpmProjectTask]:
     * the root `package.json` and the `package.json` of every workspace.
     */
    @get:InputDirectory
    @get:NormalizeLineEndings
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sharedNpmProjectDirectory: DirectoryProperty

    /**
     * The stored `package-lock.json` to install the dependencies from.
     * It is used only when the file exists.
     */
    @get:InputFiles
    @get:Optional
    @get:NormalizeLineEndings
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val lockFile: RegularFileProperty

    /** Additional arguments for `npm install`. */
    @get:Input
    abstract val args: ListProperty<String>

    /** Whether npm lifecycle scripts of the dependencies must not be run. */
    @get:Input
    abstract val ignoreScripts: Property<Boolean>

    @get:Input
    internal abstract val nodeJsRequest: Property<NodeJsRequest>

    /**
     * The KGP version. The JS shared npm project contains the npm tooling dependencies of KGP,
     * so the dependencies must be installed again when is upgraded.
     */
    @get:Input
    internal abstract val kotlinPluginVersion: Property<String>

    /**
     * Whether Gradle runs offline, so npm must not access the network either.
     * Not an input: it changes how npm gets the packages, not which packages are installed.
     */
    @get:Internal
    internal abstract val offline: Property<Boolean>

    /**
     * The directory the shared npm project is installed into.
     *
     * Not tracked: it contains `node_modules`, which is too large to fingerprint.
     * [lockFileOutput] is tracked instead, because it changes whenever the installed packages change.
     */
    @get:Internal
    abstract val installDirectory: DirectoryProperty

    /** The `package-lock.json` npm writes for the installed packages. */
    @get:OutputFile
    val lockFileOutput: Provider<RegularFile>
        get() = installDirectory.file(LockCopyTask.PACKAGE_LOCK)

    /** The installed `node_modules` directory. */
    @get:Internal
    val nodeModulesDirectory: Provider<Directory>
        get() = installDirectory.dir(NODE_MODULES)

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

        val installDirectory = installDirectory.get().asFile

        // Sync the manifests to remove the workspaces that are no longer declared,
        // but keep the installed packages and the lock file of the previous installation.
        fileSystemOperations.sync { spec ->
            spec.from(sharedNpmProjectDirectory)
            spec.into(installDirectory)
            spec.preserve { it.include("$NODE_MODULES/**", LockCopyTask.PACKAGE_LOCK, "packages/*/kotlin/**") }
        }

        // The stored lock file wins over the lock file of the previous installation.
        lockFile.orNull?.asFile?.takeIf { it.isFile }
            ?.copyTo(installDirectory.resolve(LockCopyTask.PACKAGE_LOCK), overwrite = true)

        val nodeJs = toolchainService.request(nodeJsRequest.get()).get()
        val npmCli = nodeJs.findBundledNpmCliFile()

        val npmCommand = if (npmCli != null) {
            val executable = nodeJs.executable.get()
            NpmCommand(executable, listOf(npmCli.absolutePath), File(executable).parentFile)
        } else {
            NpmCommand(if (nodeJs.platform.get().isWindows) "npm.cmd" else "npm", emptyList(), null)
        }

        execWithProgress(objects.newBuildOpLogger(), "npm install in $installDirectory", execOps = execOperations) { execSpec ->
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
            execSpec.workingDir = installDirectory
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
