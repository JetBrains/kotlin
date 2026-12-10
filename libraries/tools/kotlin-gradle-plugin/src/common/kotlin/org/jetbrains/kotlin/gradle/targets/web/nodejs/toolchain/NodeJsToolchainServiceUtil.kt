/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(ExperimentalNodeJsToolchainDsl::class)

package org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain

import org.gradle.api.Project
import org.gradle.api.invocation.Gradle
import org.gradle.api.logging.Logger
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.gradle.ExperimentalNodeJsToolchainDsl
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.*
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.Companion.kotlinPropertiesProvider
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.diagnostics.ToolingDiagnostic
import org.jetbrains.kotlin.gradle.plugin.statistics.NodeJsToolchainServiceMetrics
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrCompilation
import org.jetbrains.kotlin.gradle.targets.js.nodejs.PackageManagerEnvironment
import org.jetbrains.kotlin.gradle.targets.js.nodejs.computeNodeBinDir
import org.jetbrains.kotlin.gradle.targets.js.nodejs.computeNpmScriptFile
import org.jetbrains.kotlin.gradle.targets.js.npm.NodeJsEnvironment
import org.jetbrains.kotlin.gradle.targets.js.npm.NpmEnvironment
import org.jetbrains.kotlin.gradle.targets.js.npm.NpmProject
import org.jetbrains.kotlin.gradle.targets.web.nodejs.BaseNodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.web.nodejs.BaseNodeJsRootExtension
import org.jetbrains.kotlin.gradle.targets.web.nodejs.nodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.web.npm.ObsoleteNpmDependencyModel
import org.jetbrains.kotlin.gradle.tasks.nodejs.UsesNodeJsToolchainService
import org.jetbrains.kotlin.gradle.tasks.withType
import org.jetbrains.kotlin.gradle.utils.SingleActionPerProject
import org.jetbrains.kotlin.gradle.utils.newInstance
import org.jetbrains.kotlin.gradle.utils.property
import java.io.File

private val serviceClass = NodeJsToolchainService::class.java
internal val nodeJsServiceName = "${serviceClass.name}_${serviceClass.classLoader.hashCode()}"

internal fun <P : NodeJsToolchainService.Parameters, T : NodeJsToolchainService<P>> registerNodeJsToolchainServiceIfAbsent(
    gradle: Gradle,
    nodeJsToolchainClass: Class<T>,
    configureBuildServiceParameters: (P) -> Unit,
): Provider<out NodeJsToolchainService<out NodeJsToolchainService.Parameters>> {
    gradle.sharedServices.registrations.findByName(nodeJsServiceName)?.let {
        @Suppress("UNCHECKED_CAST")
        return it.service as Provider<NodeJsToolchainService<out NodeJsToolchainService.Parameters>>
    }

    @Suppress("UNCHECKED_CAST")
    return when (nodeJsToolchainClass) {
        DefaultNodeJsToolchainService::class.java ->
            DefaultNodeJsToolchainServiceImpl.registerIfAbsent(
                gradle,
                configureBuildServiceParameters as (DefaultNodeJsToolchainService.Parameters) -> Unit
            )

        PreInstalledNodeJsToolchainService::class.java ->
            PreInstalledNodeJsToolchainServiceImpl.registerIfAbsent(
                gradle,
                configureBuildServiceParameters as (PreInstalledNodeJsToolchainService.Parameters) -> Unit
            )

        DisabledNodeJsToolchainService::class.java ->
            DisabledNodeJsToolchainServiceImpl.registerIfAbsent(gradle)

        else ->
            gradle.sharedServices.registerIfAbsent(nodeJsServiceName, nodeJsToolchainClass) { spec ->
                configureBuildServiceParameters(spec.parameters)
            }
    }
}

internal fun registerIfAbsent(
    project: Project,
): Provider<out NodeJsToolchainService<out NodeJsToolchainService.Parameters>> {
    project.gradle.sharedServices.registrations.findByName(nodeJsServiceName)?.let {
        @Suppress("UNCHECKED_CAST")
        return it.service as Provider<NodeJsToolchainService<out NodeJsToolchainService.Parameters>>
    }

    return when (project.kotlinPropertiesProvider.nodeJsToolchainMode) {
        NodeJsToolchainMode.DOWNLOAD -> DefaultNodeJsToolchainServiceImpl.registerIfAbsent(project)
        NodeJsToolchainMode.PREINSTALLED -> PreInstalledNodeJsToolchainServiceImpl.registerIfAbsent(project)
        NodeJsToolchainMode.DISABLE -> DisabledNodeJsToolchainServiceImpl.registerIfAbsent(project.gradle)
    }
}


/**
 * Registers the [NodeJsToolchainService] selected for the build, and makes every
 * [UsesNodeJsToolchainService] task in [project] use it.
 */
@OptIn(ExperimentalNodeJsToolchainDsl::class)
internal fun registerNodeJsToolchainServiceIfAbsent(
    project: Project,
): Provider<out NodeJsToolchainService<out NodeJsToolchainService.Parameters>> {
    val serviceProvider = registerIfAbsent(project)

    SingleActionPerProject.run(project, UsesNodeJsToolchainService::class.java.name) {
        project.tasks.withType<UsesNodeJsToolchainService>().configureEach { task ->
            task.nodeJsToolchainService.value(serviceProvider).disallowChanges()
            task.usesService(serviceProvider)
        }
        NodeJsToolchainServiceMetrics.collectServiceCreated(project, serviceProvider)
    }
    return serviceProvider
}

/**
 * The oldest Node.js version the Kotlin Gradle Plugin is tested against.
 *
 * Requesting an older version is not forbidden, but produces a warning.
 */
private const val MINIMAL_SUPPORTED_NODE_JS_MAJOR_VERSION = 18

internal fun Logger.reportDiagnosticWhenNodeJsVersionUnsupported(installedVersion: NodeJsVersion) {
    val installedMajorVersion = installedVersion.majorVersion
    if (installedMajorVersion != null && installedMajorVersion < MINIMAL_SUPPORTED_NODE_JS_MAJOR_VERSION) {
        warn(
            "Node.js ${installedVersion.normalized} is not supported by the Kotlin Gradle Plugin. " +
                    "The minimal supported version is $MINIMAL_SUPPORTED_NODE_JS_MAJOR_VERSION. " +
                    "Please use Node.js $MINIMAL_SUPPORTED_NODE_JS_MAJOR_VERSION or a newer version."
        )
    }
}

/**
 * The Node.js executable inside an installed distribution.
 */
internal fun nodeJsExecutableFile(installationDir: File, platform: BuildPlatform): File {
    val binDir = computeNodeBinDir(installationDir.toPath(), platform.isWindows).toFile()
    return binDir.resolve(if (platform.isWindows) "node.exe" else "node")
}

internal enum class NodeJsToolchainMode {

    /**
     * Node.js distributions are downloaded and installed by [DefaultNodeJsToolchainServiceImpl].
     */
    DOWNLOAD,

    /**
     * A pre-installed Node.js is used by [PreInstalledNodeJsToolchainService], and nothing is downloaded.
     */
    PREINSTALLED,
    DISABLE,
    ;
}

/**
 * The Node.js executable of the old (non-toolchain) setup. It is empty when a toolchain service provisions Node.js.
 *
 * Intended to be a task input, so the task is not tied to the old executable when the toolchain is enabled.
 * Use [resolveNodeJsExecutable] to get the executable to run.
 */
@Suppress("DEPRECATION")
internal fun Provider<NodeJsToolchainService<*>>.legacyNodeJsExecutable(
    objects: ObjectFactory,
    compilation: KotlinJsIrCompilation,
): Provider<String> = flatMap {
    if (it.isNodeJsToolchainDisabled()) {
        objects.property(compilation.nodeJsEnvSpec).flatMap { it.executable }
    } else objects.property()
}

/**
 * Returns the Node.js executable provisioned by this service, or [legacyNodeExecutable] when the toolchain is disabled.
 *
 * Provisions Node.js, so it must only be called at execution time.
 */
internal fun NodeJsToolchainService<*>.resolveNodeJsExecutable(
    legacyNodeExecutable: Provider<String>,
    nodeJsRequest: Provider<NodeJsRequest>,
): String = if (this.isNodeJsToolchainDisabled()) {
    legacyNodeExecutable.get()
} else {
    request(nodeJsRequest.get()).get().executable.orNull ?: error("Node js executable should be provisioned")
}

/**
 * Returns the Node.js executable provisioned by this service, or provisioned by [npmProject] when the toolchain is disabled.
 *
 * Provisions Node.js, so it must only be called at execution time.
 */
@Suppress("DEPRECATION")
internal fun NodeJsToolchainService<*>.resolveNodeJsExecutable(
    npmProject: NpmProject,
    nodeJsRequest: Provider<NodeJsRequest>,
): String = if (isNodeJsToolchainDisabled()) {
    npmProject.nodeExecutable
} else {
    request(nodeJsRequest.get()).get().executable.orNull ?: error("Node js executable should be provisioned")
}

/**
 * The [NodeJsEnvironment] and the [PackageManagerEnvironment] to run the package manager of [nodeJsRoot] with.
 *
 * When the toolchain is disabled, they are the environments of the old (non-toolchain) setup of [nodeJs].
 *
 * Otherwise, the old setup does not download Node.js (KT-55620), so its environment points to node and npm from the PATH.
 * Then Node.js provisioned by the toolchain service is used,
 * and npm is run from npm-cli.js bundled with the provisioned Node.js, if there is one (KT-91711).
 *
 * The returned provider is derived from the build service, so it stays lazy with the configuration cache.
 * Getting its value provisions Node.js, so it must only be done at execution time.
 */
@ObsoleteNpmDependencyModel
internal fun Provider<out NodeJsToolchainService<*>>.resolvePackageManagerEnvironment(
    nodeJsRoot: BaseNodeJsRootExtension,
    nodeJs: BaseNodeJsEnvSpec,
    nodeJsRequest: Provider<NodeJsRequest>,
    reportDiagnostic: (ToolingDiagnostic) -> Unit,
): Provider<Pair<NodeJsEnvironment, PackageManagerEnvironment>> {
    // Don't capture the extensions in the lambda below: they are not compatible with the configuration cache
    val rootPackageDirectory = nodeJsRoot.rootPackageDirectory
    val packageManager = nodeJsRoot.packageManagerExtension.map { it.packageManager }
    val legacyPackageManagerEnvironment = nodeJsRoot.packageManagerExtension.map { it.environment }
    val legacyNodeExecutable = nodeJs.env.map { it.executable }

    return map { service ->
        val legacyPackageManagerEnv = legacyPackageManagerEnvironment.get()

        if (service.isNodeJsToolchainDisabled()) {
            return@map NodeJsEnvironment(rootPackageDirectory, legacyNodeExecutable.get(), packageManager.get()) to legacyPackageManagerEnv
        }

        val provisionedNodeJs = service.request(nodeJsRequest.get()).get()

        val nodeExecutable = provisionedNodeJs.executable.orNull
        if (nodeExecutable == null) {
            reportDiagnostic(KotlinToolingDiagnostics.NodeJsExecutableNotProvisioned())
            return@map null
        }

        val npmCli = provisionedNodeJs.findBundledNpmCliFile()

        val packageManagerEnv = if (legacyPackageManagerEnv is NpmEnvironment && npmCli != null) {
            NpmEnvironment(
                executable = npmCli.absolutePath,
                ignoreScripts = legacyPackageManagerEnv.ignoreScripts,
                standalone = false,
                overrides = legacyPackageManagerEnv.overrides,
            )
        } else {
            legacyPackageManagerEnv
        }

        NodeJsEnvironment(rootPackageDirectory, nodeExecutable, packageManager.get()) to packageManagerEnv
    }
}

/**
 * The npm-cli.js bundled with this Node.js distribution,
 * or null when Node.js is used from the PATH, or the distribution does not bundle npm.
 */
internal fun NodeJsExecutable.findBundledNpmCliFile(): File? {
    val nodeFile = File(executable.get())
    if (!nodeFile.isAbsolute) return null //node from path is used
    val isWindows = platform.get().isWindows
    val nodeBinDir = nodeFile.parentFile
    val nodeDir = if (isWindows) nodeBinDir else nodeBinDir.parentFile
    return computeNpmScriptFile(nodeDir.toPath(), "npm", isWindows).toFile().takeIf { it.isFile }
}

internal fun NodeJsToolchainService<*>.isNodeJsToolchainDisabled(): Boolean = this is DisabledNodeJsToolchainServiceImpl

internal fun Project.requestDefaultNodeJs(): Provider<NodeJsRequest> =
    requestNodeJs(kotlinPropertiesProvider.nodejsDefaultVersion)

/**
 * Requests Node.js [version] for the platform of the build.
 */
internal fun Project.requestNodeJs(version: Provider<NodeJsVersion>): Provider<NodeJsRequest> = provider {
    objects.newInstance<NodeJsRequest>().also {
        it.version.convention(version)
        it.platform.convention(providers.detectBuildPlatform())
    }
}
