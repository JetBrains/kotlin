/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.web.npm

import org.gradle.api.Project
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentSelector
import org.gradle.api.artifacts.result.DependencyResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.multiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrTarget
import org.jetbrains.kotlin.gradle.targets.web.KotlinWebPlatformType
import org.jetbrains.kotlin.gradle.targets.web.npm.KotlinSharedNpmProjectPlugin.Companion.installNpmDependenciesTaskName
import org.jetbrains.kotlin.gradle.targets.web.npm.shared.*
import org.jetbrains.kotlin.gradle.util.assertNoDiagnostics
import org.jetbrains.kotlin.gradle.util.assertFailsWithChainedCause
import org.jetbrains.kotlin.gradle.util.buildProject
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.enableDefaultJsDomApiDependency
import org.jetbrains.kotlin.gradle.util.enableDefaultStdlibDependency
import org.jetbrains.kotlin.gradle.util.kotlin
import org.jetbrains.kotlin.gradle.utils.named
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertContains
import kotlin.test.assertEquals

/**
 * Projects with JS or WasmJS targets consume the installed shared npm project.
 */
class SharedNpmProjectConsumerTest {

    private val root =
        buildProject(
            projectBuilder = { withName("root-project") }
        ) {
            KotlinSharedNpmProjectsRegistry.registerForSettings(gradle)
        }

    private fun kotlinProject(
        name: String,
        parent: Project = root,
        configure: KotlinMultiplatformExtension.() -> Unit,
    ): Project {
        val project = buildProjectWithMPP(projectBuilder = { withParent(parent).withName(name) }) {
            kotlin(configure)
        }
        return project.evaluate()
    }

    /** The task of this provider project that installs the [platform] shared npm project. */
    private fun Project.installTask(platform: KotlinWebPlatformType): KotlinInstallNpmDependenciesTask =
        tasks.named<KotlinInstallNpmDependenciesTask>(installNpmDependenciesTaskName(platform)).get()

    /** The install directory that this provider project offers for [platform]. */
    private fun Project.expectedInstallDirectory(platform: KotlinWebPlatformType): File =
        installTask(platform).sharedNpmProjectDirectory.get().asFile

    /** The lock file that this provider project offers for [platform]. */
    private fun Project.expectedLockFile(platform: KotlinWebPlatformType): File =
        installTask(platform).lockFileOutput.get().asFile

    private fun assertNoSharedNpmProject(lib: Project) {
        assertEquals(emptySet(), lib.sharedNpmProjectPackageLock(KotlinWebPlatformType.JS).files)
        val failure = assertFailsWithChainedCause<IllegalStateException> {
            lib.sharedNpmProjectDirectory(KotlinWebPlatformType.JS).get()
        }
        assertContains(failure.message.orEmpty(), "Expected one 'js' shared npm project for ${lib.path}, but found 0")
    }

    /** The results of the dependencies on project [projectPath], by the name of the resolvable configuration that has them. */
    private fun Project.dependenciesOnProject(projectPath: String): Map<String, List<DependencyResult>> =
        configurations.filter { it.isCanBeResolved }
            .associate { configuration ->
                configuration.name to configuration.incoming.resolutionResult.allDependencies.filter {
                    (it.requested as? ProjectComponentSelector)?.projectPath == projectPath
                }
            }
            .filterValues { it.isNotEmpty() }

    private fun Project.sharedNpmWorkspaces(): List<File> =
        multiplatformExtension.targets.filterIsInstance<KotlinJsIrTarget>()
            .flatMap { it.compilations }
            .map { it.sharedNpmWorkspaceDirectory().get().asFile }

    @Test
    fun `projects resolve the installed shared npm project of their platforms`() {
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
        val lib = kotlinProject("lib") {
            js { nodejs() }
            wasmJs { nodejs() }
        }

        KotlinWebPlatformType.entries.forEach { platform ->
            assertEquals(root.expectedInstallDirectory(platform), lib.sharedNpmProjectDirectory(platform).get().asFile)
            assertEquals(listOf(root.expectedLockFile(platform)), lib.sharedNpmProjectPackageLock(platform).files.toList())
        }
    }

    @Test
    fun `the lock file carries the dependency on the install task`() {
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
        val lib = kotlinProject("lib") { js { nodejs() } }

        assertEquals(
            setOf(root.installTask(KotlinWebPlatformType.JS)),
            lib.sharedNpmProjectPackageLock(KotlinWebPlatformType.JS).buildDependencies.getDependencies(null),
        )
    }

    @Test
    fun `the install directory carries no dependency on the install task`() {
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
        val lib = kotlinProject("lib") { js { nodejs() } }

        // Tasks use locations inside it before the install runs, for example as their output directory.
        assertEquals(
            emptySet(),
            lib.maybeCreateSharedNpmInstallDirectoryResolver(KotlinWebPlatformType.JS).incoming.files
                .buildDependencies.getDependencies(null),
        )
    }

    @Test
    fun `each compilation has a workspace in the installation of its platform`() {
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)

        KotlinWebPlatformType.entries.forEach { platform ->
            val lib = kotlinProject("lib-${platform.platformName}") {
                when (platform) {
                    KotlinWebPlatformType.JS -> js { nodejs() }
                    KotlinWebPlatformType.WasmJS -> wasmJs { nodejs() }
                }
            }

            val workspaces = lib.sharedNpmWorkspaces()
            assertEquals(2, workspaces.size, "main and test compilations of $platform, but got $workspaces")
            assertEquals(workspaces.size, workspaces.toSet().size, "Each compilation must have its own workspace, but got $workspaces")
            workspaces.forEach { workspace ->
                assertEquals(root.expectedInstallDirectory(platform).resolve("packages"), workspace.parentFile)
            }
        }
    }

    @Test
    fun `targets of the same platform share the installation, with a workspace per compilation`() {
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
        val lib = kotlinProject("lib") {
            js("browser") { browser() }
            js("node") { nodejs() }
        }

        val workspaces = lib.sharedNpmWorkspaces()

        assertEquals(4, workspaces.size, "main and test compilations of both targets")
        assertEquals(workspaces.size, workspaces.toSet().size, "Each compilation must have its own workspace, but got $workspaces")
        workspaces.forEach { workspace ->
            assertEquals(root.expectedInstallDirectory(KotlinWebPlatformType.JS).resolve("packages"), workspace.parentFile)
        }
    }

    @Test
    fun `the shared npm project can be provided by a non-root project`() {
        val manager = buildProject(projectBuilder = { withParent(root).withName("npm-manager") })
        manager.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
        val lib = kotlinProject("lib") { js { nodejs() } }

        assertEquals(
            manager.expectedInstallDirectory(KotlinWebPlatformType.JS),
            lib.sharedNpmProjectDirectory(KotlinWebPlatformType.JS).get().asFile,
        )
    }

    @Test
    fun `the project providing the shared npm project can have JS targets itself`() {
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
        root.plugins.apply("org.jetbrains.kotlin.multiplatform")
        root.kotlin { js { nodejs() } }
        root.evaluate()

        assertEquals(
            root.expectedInstallDirectory(KotlinWebPlatformType.JS),
            root.sharedNpmProjectDirectory(KotlinWebPlatformType.JS).get().asFile,
        )
    }

    @Test
    fun `resolving the installed shared npm project does not stop collecting projects`() {
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
        val early = kotlinProject("early") { js { nodejs() } }
        early.sharedNpmProjectDirectory(KotlinWebPlatformType.JS).get()

        val late = kotlinProject("late") { js { nodejs() } }

        late.assertNoDiagnostics(KotlinToolingDiagnostics.SharedNpmProjectRegisteredTooLate)
    }

    @Test
    fun `without a project providing the shared npm project, the lock file is empty and the install directory fails`() {
        val lib = kotlinProject("lib") { js { nodejs() } }

        assertNoSharedNpmProject(lib)
    }

    @Test
    fun `without the registry, the lock file is empty and the install directory fails`() {
        val rootWithoutRegistry = buildProject(projectBuilder = { withName("root-without-registry") })
        rootWithoutRegistry.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
        val lib = kotlinProject("lib", parent = rootWithoutRegistry) { js { nodejs() } }

        // The root project provides the shared npm project, but without the registry the projects with targets cannot find it.
        assertNoSharedNpmProject(lib)
    }

    @Test
    fun `resolving every resolvable configuration selects the shared npm project unambiguously, and only for the shared npm project`() {
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
        val lib = buildProjectWithMPP(
            projectBuilder = { withParent(root).withName("lib") },
            preApplyCode = {
                enableDefaultStdlibDependency(false)
                enableDefaultJsDomApiDependency(false)
            },
        ) {
            kotlin { js { nodejs() } }
        }
        lib.evaluate()

        // For example, the documented idiom to write dependency locks resolves every resolvable configuration.
        val dependenciesOnProvider = lib.dependenciesOnProject(":")

        assertEquals(
            setOf("kotlinSharedNpmLockFileJsResolver", "kotlinSharedNpmInstallDirectoryJsResolver"),
            dependenciesOnProvider.keys,
        )
        dependenciesOnProvider.forEach { (configurationName, results) ->
            assertEquals(
                emptyList(),
                results.filterNot { it is ResolvedDependencyResult },
                "$configurationName must resolve the shared npm project unambiguously",
            )
        }
    }

    @Test
    fun `a second project providing the shared npm project fails`() {
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
        val manager = buildProject(projectBuilder = { withParent(root).withName("npm-manager") })

        val failure = assertFailsWithChainedCause<IllegalStateException> {
            manager.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
        }
        assertEquals(
            "The 'js' shared npm project is already provided by project ':', so project ':npm-manager' cannot provide it too. " +
                    "Apply the KotlinSharedNpmProjectPlugin to only one project.",
            failure.message,
        )
    }

    @Test
    fun `a project dependency on the project providing the shared npm project selects its Kotlin variants`() {
        root.enableDefaultStdlibDependency(false)
        root.enableDefaultJsDomApiDependency(false)
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
        root.plugins.apply("org.jetbrains.kotlin.multiplatform")
        root.kotlin { js { nodejs() } }
        root.evaluate()

        val lib = buildProjectWithMPP(
            projectBuilder = { withParent(root).withName("lib") },
            preApplyCode = {
                enableDefaultStdlibDependency(false)
                enableDefaultJsDomApiDependency(false)
            },
        ) {
            kotlin {
                js { nodejs() }
                sourceSets.getByName("commonMain").dependencies {
                    implementation(project(":"))
                }
            }
        }
        lib.evaluate()

        // The shared npm project's variants must only be selected by the shared npm project resolvers.
        assertEquals(
            mapOf(
                "jsCompileClasspath" to listOf("jsApiElements"),
                "jsRuntimeClasspath" to listOf("jsRuntimeElements"),
            ),
            listOf("jsCompileClasspath", "jsRuntimeClasspath").associateWith { configurationName ->
                lib.configurations.getByName(configurationName).incoming.resolutionResult.allDependencies
                    .filterIsInstance<ResolvedDependencyResult>()
                    .filter { (it.selected.id as? ProjectComponentIdentifier)?.projectPath == ":" }
                    .map { it.resolvedVariant.displayName }
            },
        )
    }
}
