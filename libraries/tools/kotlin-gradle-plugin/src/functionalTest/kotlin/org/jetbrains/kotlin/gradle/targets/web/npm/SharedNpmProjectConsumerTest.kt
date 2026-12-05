/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.web.npm

import org.gradle.api.Project
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.artifacts.type.ArtifactTypeDefinition
import org.gradle.api.attributes.Usage
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.multiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.targets.js.KotlinWasmTargetAttribute
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrTarget
import org.jetbrains.kotlin.gradle.targets.web.KotlinWebPlatformType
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

    private fun Project.setupOutputDirectory(platform: KotlinWebPlatformType): File =
        tasks.named<KotlinSetupSharedNpmProjectTask>(platform.setupSharedNpmProjectTaskName)
            .get().outputDirectory.get().asFile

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
            // TODO KT-91655 Expect the installation directory and the lock file of the install task.
            val installDirectory = root.setupOutputDirectory(platform)
            assertEquals(installDirectory, lib.sharedNpmInstallDirectory(platform).get().asFile)
            assertEquals(listOf(installDirectory.resolve("package.json")), lib.sharedNpmLockFile(platform).files.toList())
        }
    }

    @Test
    fun `the installed shared npm project carries the dependency on the task that provides it`() {
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
        val lib = kotlinProject("lib") { js { nodejs() } }

        // TODO KT-91655 Expect the install task.
        val setupTask = root.tasks.getByName(KotlinWebPlatformType.JS.setupSharedNpmProjectTaskName)
        assertEquals(setOf(setupTask), lib.sharedNpmLockFile(KotlinWebPlatformType.JS).buildDependencies.getDependencies(null))
    }

    @Test
    fun `targets of the same platform share the installation, with a workspace per compilation`() {
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
        val lib = kotlinProject("lib") {
            js("browser") { browser() }
            js("node") { nodejs() }
        }

        val installDirectory = root.setupOutputDirectory(KotlinWebPlatformType.JS)
        val workspaces = lib.sharedNpmWorkspaces()

        assertEquals(4, workspaces.size, "main and test compilations of both targets")
        assertEquals(workspaces.size, workspaces.toSet().size, "Each compilation must have its own workspace, but got $workspaces")
        workspaces.forEach { workspace ->
            assertEquals(installDirectory.resolve("packages"), workspace.parentFile)
        }
    }

    @Test
    fun `WasmJS compilations have workspaces in the WasmJS installation`() {
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
        val lib = kotlinProject("lib") { wasmJs { nodejs() } }

        val installDirectory = root.setupOutputDirectory(KotlinWebPlatformType.WasmJS)
        val workspaces = lib.sharedNpmWorkspaces()

        assertEquals(2, workspaces.size, "main and test compilations")
        assertEquals(workspaces.size, workspaces.toSet().size, "Each compilation must have its own workspace, but got $workspaces")
        workspaces.forEach { workspace ->
            assertEquals(installDirectory.resolve("packages"), workspace.parentFile)
        }
    }

    @Test
    fun `the shared npm project can be provided by a non-root project`() {
        val manager = buildProject(projectBuilder = { withParent(root).withName("npm-manager") })
        manager.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
        val lib = kotlinProject("lib") { js { nodejs() } }

        assertEquals(
            manager.setupOutputDirectory(KotlinWebPlatformType.JS),
            lib.sharedNpmInstallDirectory(KotlinWebPlatformType.JS).get().asFile,
        )
    }

    @Test
    fun `the project providing the shared npm project can have JS targets itself`() {
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
        root.plugins.apply("org.jetbrains.kotlin.multiplatform")
        root.kotlin { js { nodejs() } }
        root.evaluate()

        assertEquals(
            root.setupOutputDirectory(KotlinWebPlatformType.JS),
            root.sharedNpmInstallDirectory(KotlinWebPlatformType.JS).get().asFile,
        )
    }

    @Test
    fun `resolving the installed shared npm project does not stop collecting projects`() {
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
        val early = kotlinProject("early") { js { nodejs() } }
        early.sharedNpmInstallDirectory(KotlinWebPlatformType.JS).get()

        val late = kotlinProject("late") { js { nodejs() } }

        late.assertNoDiagnostics(KotlinToolingDiagnostics.SharedNpmProjectRegisteredTooLate)
    }

    @Test
    fun `without a shared npm project the installation directory cannot be queried`() {
        val lib = kotlinProject("lib") { js { nodejs() } }

        assertEquals(emptySet(), lib.sharedNpmLockFile(KotlinWebPlatformType.JS).files)
        val failure = assertFailsWithChainedCause<IllegalStateException> {
            lib.sharedNpmInstallDirectory(KotlinWebPlatformType.JS).get()
        }
        assertContains(failure.message.orEmpty(), "Expected one 'js' shared npm project for :lib, but found 0")
    }

    @Test
    fun `without the registry nothing is resolved`() {
        val rootWithoutRegistry = buildProject(projectBuilder = { withName("root-without-registry") })
        val lib = kotlinProject("lib", parent = rootWithoutRegistry) { js { nodejs() } }

        val resolver = lib.configurations.getByName(KotlinWebPlatformType.JS.sharedNpmProjectResolverConfigurationName)
        assertEquals(emptyList(), resolver.allDependencies.toList())
        assertEquals(emptySet(), lib.sharedNpmLockFile(KotlinWebPlatformType.JS).files)
    }

    @Test
    fun `the shared npm project offers the lock file and the installation directory per platform`() {
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)

        KotlinWebPlatformType.entries.forEach { platform ->
            val elements = root.configurations.getByName(platform.sharedNpmProjectElementsConfigurationName)
            assertEquals("kotlinSharedNpmProject", elements.attributes.getAttribute(Usage.USAGE_ATTRIBUTE)?.name)
            val expectedPlatformType = when (platform) {
                KotlinWebPlatformType.JS -> KotlinPlatformType.js
                KotlinWebPlatformType.WasmJS -> KotlinPlatformType.wasm
            }
            assertEquals(expectedPlatformType, elements.attributes.getAttribute(KotlinPlatformType.attribute))
            if (platform == KotlinWebPlatformType.WasmJS) {
                assertEquals(KotlinWasmTargetAttribute.js, elements.attributes.getAttribute(KotlinWasmTargetAttribute.wasmTargetAttribute))
            }

            // TODO KT-91655 Expect the lock file and the installation directory of the install task.
            val setupOutputDirectory = root.setupOutputDirectory(platform)
            assertEquals(
                listOf(setupOutputDirectory.resolve("package.json") to "kotlin-shared-npm-lock-file"),
                elements.outgoing.artifacts.map { it.file to it.type },
            )
            val installDirectoryVariant = elements.outgoing.variants.single()
            assertEquals("installDirectory", installDirectoryVariant.name)
            assertEquals(
                "kotlin-shared-npm-install-directory",
                installDirectoryVariant.attributes.getAttribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE),
            )
            assertEquals(listOf(setupOutputDirectory), installDirectoryVariant.artifacts.map { it.file })
        }
    }

    @Test
    fun `resolving the shared npm project without an artifact view gives the lock file`() {
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
        val lib = kotlinProject("lib") { js { nodejs() } }

        // For example, the documented idiom to write dependency locks resolves every resolvable configuration like this.
        // TODO KT-91655 Expect the lock file of the install task.
        assertEquals(
            listOf(root.setupOutputDirectory(KotlinWebPlatformType.JS).resolve("package.json")),
            lib.configurations.getByName("kotlinSharedNpmProjectJsResolver").resolve().toList(),
        )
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
