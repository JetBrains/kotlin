/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.js.ir

import org.gradle.api.Action
import org.gradle.language.base.plugins.LifecycleBasePlugin
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.plugin.mpp.isMain
import org.jetbrains.kotlin.gradle.targets.js.dsl.KotlinJsBinaryMode
import org.jetbrains.kotlin.gradle.targets.js.internal.jsToolingProject
import org.jetbrains.kotlin.gradle.targets.js.ir.DistributionWithImportMapTask.Companion.VENDORS_FOLDER
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrSubTarget.Companion.DISTRIBUTION_TASK_NAME
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrSubTarget.Companion.RUN_TASK_NAME
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsPlugin.Companion.kotlinNodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsRootPlugin.Companion.kotlinNodeJsRootExtension
import org.jetbrains.kotlin.gradle.targets.js.npm.npmProject
import org.jetbrains.kotlin.gradle.targets.js.npm.tasks.KotlinImportMapGenerateTask
import org.jetbrains.kotlin.gradle.targets.js.npm.tasks.locateOrRegisterImportMapGenerateTask
import org.jetbrains.kotlin.gradle.targets.js.webTargetVariant
import org.jetbrains.kotlin.gradle.targets.web.checkWebIsolatedProjectsSupportOff
import org.jetbrains.kotlin.gradle.tasks.KotlinWasmDevServer
import org.jetbrains.kotlin.gradle.tasks.dependsOn
import org.jetbrains.kotlin.gradle.tasks.registerTask
import org.jetbrains.kotlin.gradle.utils.domainObjectSet
import org.jetbrains.kotlin.gradle.utils.withType
import org.jetbrains.kotlin.util.capitalizeDecapitalize.toLowerCaseAsciiOnly
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsPlugin.Companion.kotlinNodeJsEnvSpec as wasmKotlinNodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsRootPlugin.Companion.kotlinNodeJsRootExtension as wasmKotlinNodeJsRootExtension

@ExperimentalWasmDsl
internal class NoBundleConfigurator(
    private val subTarget: KotlinBrowserJsIr,
) : SubTargetConfigurator<KotlinWasmDevServer, KotlinWasmDevServer> {

    private val project = subTarget.project

    private val nodeJsRoot by lazy {
        project.checkWebIsolatedProjectsSupportOff { "${subTarget.target.name} no-bundle distribution" }
        subTarget.target.webTargetVariant(
            { project.jsToolingProject().kotlinNodeJsRootExtension },
            { project.jsToolingProject().wasmKotlinNodeJsRootExtension },
        )
    }

    private val nodeJs = subTarget.target.webTargetVariant(
        { project.kotlinNodeJsEnvSpec },
        { project.wasmKotlinNodeJsEnvSpec },
    )

    private val runTaskConfigurations = project.objects.domainObjectSet<Action<KotlinWasmDevServer>>()

    /**
     * Configures production distribution with an import map.
     *
     * Unlike the development import map ([importMapTask]), which resolves dependencies directly from local `node_modules`,
     * production builds use [importMapDistTaskHolder] with flattened paths prefixed with `./vendors`.
     * [DistributionWithImportMapTask] then copies the required npm dependencies into the `vendors` directory for standalone deployment.
     *
     * In development, resolving directly from `node_modules` avoids the overhead of copying dependencies for multiple dev tasks (run, test)
     * For production distributions, copying into `vendors` is performed once to produce a self-contained bundle.
     */
    override fun setupBuild(compilation: KotlinJsIrCompilation) {
        val npmProject = compilation.npmProject

        val importMapTaskHolder = compilation.locateOrRegisterImportMapGenerateTask()

        compilation.binaries
            .withType<Executable>()
            .configureEach { binary ->
                val mode = binary.mode
                if (mode != KotlinJsBinaryMode.PRODUCTION) return@configureEach

                val importMapDistTaskHolder = project.registerTask<KotlinImportMapGenerateTask>(npmProject.generateImportMapDistTaskName) {
                    // DistributionWithImportMapTask copies vendors according to the import map of importMapTaskHolder,
                    // so both import maps have to be generated from the same directories
                    @Suppress("DEPRECATION")
                    it.nodeModulesDirectory.convention(importMapTaskHolder.flatMap { devTask -> devTask.nodeModulesDirectory })
                    it.rootDirectory.set(project.rootDir)
                    it.installArtifacts.from(nodeJsRoot.npmInstallTaskProvider.map { it.additionalFiles })
                    @Suppress("DEPRECATION")
                    it.inputDirectory.convention(importMapTaskHolder.flatMap { devTask -> devTask.inputDirectory })
                    it.dependsOn(binary.linkSyncTask)
                    it.importMapFile.convention(project.layout.buildDirectory.file("kotlin/${it.name}/importmap.json"))
                    it.importMapLoaderFile.convention(project.layout.buildDirectory.file("kotlin/${it.name}/importmap-loader.js"))
                    @Suppress("DEPRECATION")
                    it.flattenPaths.convention(true)
                    @Suppress("DEPRECATION")
                    it.pathPrefix.convention("./$VENDORS_FOLDER")
                    it.getIsWindows.value(nodeJs.env.map { it.isWindows }).disallowChanges()
                }

                val distributionTask = subTarget.registerSubTargetTask<DistributionWithImportMapTask>(
                    subTarget.disambiguateCamelCased(
                        if (binary.mode == KotlinJsBinaryMode.PRODUCTION && binary.compilation.isMain())
                            ""
                        else
                            binary.name,
                        DISTRIBUTION_TASK_NAME,
                    )
                ) {
                    it.mainDirectory.fileProvider(binary.linkSyncTask.flatMap { it.destinationDirectory })
                    it.importMapLoader.set(importMapDistTaskHolder.flatMap { it.importMapLoaderFile })
                    it.importMapFile.set(importMapTaskHolder.flatMap { it.importMapFile })
                    it.outputDirectory.set(binary.distribution.outputDirectory)
                    it.dependsOn(nodeJsRoot.packageManagerExtension.map { it.postInstallTasks })
                }

                val assembleTaskProvider = project.tasks.named(LifecycleBasePlugin.ASSEMBLE_TASK_NAME)
                assembleTaskProvider.dependsOn(distributionTask)
            }
    }

    override fun setupRun(compilation: KotlinJsIrCompilation) {

        val importMapTaskHolder = compilation.locateOrRegisterImportMapGenerateTask()

        compilation.binaries
            .withType<Executable>()
            .configureEach { binary ->
                val mode = binary.mode
                if (mode != KotlinJsBinaryMode.DEVELOPMENT) return@configureEach

                val linkSyncTask = binary.linkSyncTask

                subTarget.registerSubTargetTask<KotlinWasmDevServerTaskImpl>(
                    subTarget.disambiguateCamelCased(
                        binary.executeTaskBaseName,
                        RUN_TASK_NAME
                    )
                ) { task ->
                    task.description = "start a simple development server serving ${mode.name.toLowerCaseAsciiOnly()} files"

                    task.contentDirectory.fileProvider(
                        linkSyncTask.flatMap { it.destinationDirectory }
                    )

                    runTaskConfigurations.all {
                        it.execute(task)
                    }

                    task.dependsOn(nodeJsRoot.packageManagerExtension.map { it.postInstallTasks })
                }

                binary.linkSyncTask.configure { syncTask ->
                    syncTask.from.from(importMapTaskHolder.map { it.importMapLoaderFile })
                }
            }
    }

    override fun configureBuild(body: Action<KotlinWasmDevServer>) {
        // Dev server doesn't produce build artifacts
    }

    override fun configureRun(body: Action<KotlinWasmDevServer>) {
        runTaskConfigurations.add(body)
    }
}
