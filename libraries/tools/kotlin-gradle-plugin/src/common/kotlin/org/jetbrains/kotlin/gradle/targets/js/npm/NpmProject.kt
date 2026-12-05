/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.js.npm

import org.gradle.api.Project
import org.gradle.api.file.Directory
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.gradle.plugin.mpp.disambiguateName
import org.jetbrains.kotlin.gradle.plugin.mpp.fileExtension
import org.jetbrains.kotlin.gradle.targets.js.dsl.KotlinJsTargetDsl
import org.jetbrains.kotlin.gradle.targets.js.internal.jsToolingProject
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrCompilation
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsPlugin.Companion.kotlinNodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsRootPlugin.Companion.kotlinNodeJsRootExtension
import org.jetbrains.kotlin.gradle.targets.js.npm.tasks.KotlinImportMapGenerateTask
import org.jetbrains.kotlin.gradle.targets.js.npm.tasks.KotlinPackageJsonTask
import org.jetbrains.kotlin.gradle.targets.js.webTargetVariant
import org.jetbrains.kotlin.gradle.targets.web.WebIsolatedProjectsSupport
import org.jetbrains.kotlin.gradle.targets.web.npm.ObsoleteNpmDependencyModel
import org.jetbrains.kotlin.gradle.targets.web.npm.shared.sharedNpmInstallDirectory
import org.jetbrains.kotlin.gradle.targets.web.npm.shared.sharedNpmWorkspaceDirectory
import org.jetbrains.kotlin.gradle.targets.web.npm.shared.webPlatformType
import org.jetbrains.kotlin.gradle.targets.web.webIsolatedProjectsSupport
import org.jetbrains.kotlin.gradle.utils.getFile
import org.jetbrains.kotlin.utils.addToStdlib.runIf
import java.io.Serializable
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsPlugin.Companion.kotlinNodeJsEnvSpec as wasmKotlinNodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsRootPlugin.Companion.kotlinNodeJsRootExtension as wasmKotlinNodeJsRootExtension

@get:ObsoleteNpmDependencyModel
val KotlinJsIrCompilation.npmProject: NpmProject
    get() = NpmProject(this)

/**
 * Basic info for [NpmProject] created from [compilation].
 * This class contains only basic info.
 *
 * More info can be obtained from [org.jetbrains.kotlin.gradle.targets.js.npm.resolver.KotlinCompilationNpmResolution],
 * which is available after project resolution (after [org.jetbrains.kotlin.gradle.targets.js.npm.tasks.KotlinNpmInstallTask] execution).
 */
@ObsoleteNpmDependencyModel
open class NpmProject(@Transient val compilation: KotlinJsIrCompilation) : Serializable {
    val compilationName = compilation.disambiguatedName

    private val extension: Provider<String> = compilation.fileExtension

    val name: Provider<String> = compilation.outputModuleName

    @delegate:Transient
    val nodeJsRoot by lazy {
        compilation.webTargetVariant(
            { project.jsToolingProject().kotlinNodeJsRootExtension },
            { project.jsToolingProject().wasmKotlinNodeJsRootExtension },
        )
    }

    @delegate:Transient
    val nodeJs by lazy {
        compilation.webTargetVariant(
            { project.kotlinNodeJsEnvSpec },
            { project.wasmKotlinNodeJsEnvSpec },
        )
    }

    /**
     * The npm workspace of [compilation].
     *
     * With [WebIsolatedProjectsSupport.Preview], the workspace in the shared npm project, see [sharedNpmWorkspaceDirectory].
     */
    val dir: Provider<Directory> = when (compilation.project.webIsolatedProjectsSupport) {
        WebIsolatedProjectsSupport.Off -> nodeJsRoot.projectPackagesDirectory.zip(name) { directory, name -> directory.dir(name) }
        WebIsolatedProjectsSupport.Preview -> compilation.sharedNpmWorkspaceDirectory()
    }

    val target: KotlinJsTargetDsl
        get() = compilation.target

    val project: Project
        get() = target.project

    /**
     * The `node_modules` directory that npm installs the dependencies of all workspaces into.
     */
    val nodeModulesDir: Provider<Directory> = when (compilation.project.webIsolatedProjectsSupport) {
        WebIsolatedProjectsSupport.Off -> nodeJsRoot.rootPackageDirectory
        WebIsolatedProjectsSupport.Preview -> compilation.sharedNpmProvider("node_modules directory") {
            project.sharedNpmInstallDirectory(checkNotNull(target.webPlatformType))
        }
    }.map { it.dir(NODE_MODULES) }

    val packageJsonFile: Provider<RegularFile>
        get() = dir.map { it.file(PACKAGE_JSON) }

    val packageJsonTaskName: String
        get() = compilation.disambiguateName("packageJson")

    val packageJsonTask: KotlinPackageJsonTask
        get() = project.tasks.getByName(packageJsonTaskName) as KotlinPackageJsonTask

    val packageJsonTaskPath: String
        get() = packageJsonTask.path

    val dist: Provider<Directory>
        get() = dir.map { it.dir(DIST_FOLDER) }

    val main: Provider<String> = extension.zip(name) { ext, name ->
        "${DIST_FOLDER}/$name.$ext"
    }

    private val typesFileExtension = extension
        .zip(compilation.target.shouldGenerateTypeScriptDefinitions) { extension, shouldGenerateTypeScriptDefinitions ->
            runIf(shouldGenerateTypeScriptDefinitions) {
                when (extension) {
                    "mjs" -> "d.mts"
                    "js" -> "d.ts"
                    else -> error("Illegal JS-file extension provided: $extension")
                }
            }
        }

    val typesFileName: Provider<String> = name.zip(typesFileExtension) { name, extension ->
        "$name.$extension"
    }

    val typesFilePath: Provider<String> = typesFileName.map { "$DIST_FOLDER/$it" }

    val publicPackageJsonTaskName: String
        get() = compilation.disambiguateName(PublicPackageJsonTask.NAME)

    val generateImportMapTaskName: String
        get() = compilation.disambiguateName(KotlinImportMapGenerateTask.NAME + "Server")

    val generateImportMapDistTaskName: String
        get() = compilation.disambiguateName(KotlinImportMapGenerateTask.NAME + "Dist")

    internal val modules by lazy {
        NpmProjectModules(dir.getFile())
    }

    @Deprecated("Use nodeJsToolchainService instead")
    internal val nodeExecutable by lazy {
        nodeJs.executable.get()
    }

    override fun toString() = "NpmProject(${name.get()})"

    @ObsoleteNpmDependencyModel
    companion object {
        const val PACKAGE_JSON = "package.json"
        const val NODE_MODULES = "node_modules"
        const val DIST_FOLDER = "kotlin"
    }
}

/**
 * Returns [provider], or for WASI compilations, which don't use npm, a provider that fails when queried.
 */
private fun KotlinJsIrCompilation.sharedNpmProvider(
    usage: String,
    provider: KotlinJsIrCompilation.() -> Provider<Directory>,
): Provider<Directory> =
    if (target.webPlatformType == null) {
        project.provider { error("The $usage of $this is not available: WASI compilations don't use npm.") }
    } else {
        provider()
    }
