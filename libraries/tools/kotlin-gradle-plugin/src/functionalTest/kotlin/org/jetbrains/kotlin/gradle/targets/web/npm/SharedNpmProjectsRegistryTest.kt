/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.web.npm

import org.gradle.api.Project
import org.gradle.api.artifacts.dsl.DependencyHandler
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.multiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.diagnostics.kotlinToolingDiagnosticsCollector
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrTarget
import org.jetbrains.kotlin.gradle.targets.web.KotlinWebPlatformType
import org.jetbrains.kotlin.gradle.targets.web.npm.shared.KotlinSetupSharedNpmProjectTask
import org.jetbrains.kotlin.gradle.targets.web.npm.shared.KotlinSharedNpmProjectsRegistry
import org.jetbrains.kotlin.gradle.targets.web.npm.shared.npmSharedDependenciesConfigurationName
import org.jetbrains.kotlin.gradle.util.*
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SharedNpmProjectsRegistryTest {

    private val root = buildProject(projectBuilder = { withName("root-project") }) {
        KotlinSharedNpmProjectsRegistry.registerForSettings(gradle)
        plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
    }

    private fun subproject(
        name: String,
        parent: Project = root,
        webIsolatedProjectsSupportPreview: Boolean = false,
        configure: KotlinMultiplatformExtension.() -> Unit,
    ): Project {
        val project = buildProjectWithMPP(
            projectBuilder = { withParent(parent).withName(name) },
            preApplyCode = {
                if (webIsolatedProjectsSupportPreview) enableWebIsolatedProjectsSupportPreview()
            },
        ) {
            kotlin(configure)
        }
        return project.evaluate()
    }

    private fun reportFiles(platformType: KotlinPlatformType, vararg projects: Project): List<File> =
        projects
            .flatMap { it.multiplatformExtension.targets.filterIsInstance<KotlinJsIrTarget>() }
            .filter { it.platformType == platformType }
            .flatMap { it.compilations }
            .map { it.npmDependenciesReportFile() }
            .sorted()

    private fun resolvedFiles(configurationName: String, project: Project = root): List<File> =
        project.configurations.getByName(configurationName).incoming.artifactView { it.lenient(true) }.files.files.sorted()

    /** Unlike [resolvedFiles], keeps duplicates, so a report collected twice shows up. */
    private fun resolvedJsReportArtifacts(project: Project = root): List<File> =
        project.configurations.getByName("kotlinNpmDependenciesReportJsResolver")
            .incoming.artifactView { it.lenient(true) }.artifacts.map { it.file }.sorted()

    @Test
    fun `projects with JS or WasmJS targets are added to the shared npm project without declaring them on the root`() {
        val jsBrowser = subproject("js-browser") { js { browser() } }
        val wasmJsBrowser = subproject("wasm-js-browser") { wasmJs { browser() } }
        val jsAndWasmJs = subproject("js-and-wasm-js") {
            js { nodejs() }
            wasmJs { nodejs() }
        }
        subproject("jvm") { jvm() }

        assertEquals(
            reportFiles(KotlinPlatformType.js, jsBrowser, jsAndWasmJs),
            resolvedFiles("kotlinNpmDependenciesReportJsResolver"),
        )
        assertEquals(
            reportFiles(KotlinPlatformType.wasm, wasmJsBrowser, jsAndWasmJs),
            resolvedFiles("kotlinNpmDependenciesReportWasmJsResolver"),
        )
        jsBrowser.assertNoDiagnostics(KotlinToolingDiagnostics.SharedNpmProjectRegisteredTooLate)
    }

    @Test
    fun `projects configured after the shared npm project resolved its dependencies are not collected and warn`() {
        val early = subproject("early") { js { browser() } }
        assertEquals(
            reportFiles(KotlinPlatformType.js, early),
            resolvedFiles("kotlinNpmDependenciesReportJsResolver"),
        )

        val late = subproject("late") {
            js { browser() }
            wasmJs { browser() }
        }

        // Reported once, although :late has both JS and WasmJS targets.
        late.kotlinToolingDiagnosticsCollector.getDiagnosticsForProject(late.path)
            .assertContainsSingleDiagnostic(KotlinToolingDiagnostics.SharedNpmProjectRegisteredTooLate)
        late.assertContainsDiagnostic(KotlinToolingDiagnostics.SharedNpmProjectRegisteredTooLate(late.path))
        assertEquals(
            reportFiles(KotlinPlatformType.js, early),
            resolvedFiles("kotlinNpmDependenciesReportJsResolver"),
        )
        early.assertNoDiagnostics(KotlinToolingDiagnostics.SharedNpmProjectRegisteredTooLate)
    }

    @Test
    fun `reading one platform also seals the other platforms`() {
        val early = subproject("early") {
            js { browser() }
            wasmJs { browser() }
        }
        // Read only JS. This seals the registry for every platform.
        assertEquals(
            reportFiles(KotlinPlatformType.js, early),
            resolvedFiles("kotlinNpmDependenciesReportJsResolver"),
        )

        // WasmJS-only, so the warning can only come from the WasmJS registration.
        val lateWasmJs = subproject("late-wasm-js") { wasmJs { browser() } }

        lateWasmJs.assertContainsDiagnostic(KotlinToolingDiagnostics.SharedNpmProjectRegisteredTooLate(lateWasmJs.path))
        assertEquals(
            reportFiles(KotlinPlatformType.wasm, early),
            resolvedFiles("kotlinNpmDependenciesReportWasmJsResolver"),
        )
    }

    @Test
    fun `without the settings plugin projects are not collected`() {
        val rootWithoutSettingsPlugin = buildProject(projectBuilder = { withName("root-without-settings-plugin") }) {
            plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
        }
        subproject("js-browser", parent = rootWithoutSettingsPlugin) { js { browser() } }

        assertEquals(
            emptyList(),
            resolvedFiles("kotlinNpmDependenciesReportJsResolver", rootWithoutSettingsPlugin),
        )

        val registryNames = rootWithoutSettingsPlugin.gradle.sharedServices.registrations.names
            .filter { it.startsWith("KotlinSharedNpmProjectsRegistry") }
        assertEquals(emptyList(), registryNames, "KGP must not register the registry itself")
    }

    @Test
    fun `without the shared npm project no warning is reported`() {
        val rootWithoutSharedNpmProject = buildProject(projectBuilder = { withName("root-without-shared-npm-project") })
        val jsBrowser = subproject("js-browser", parent = rootWithoutSharedNpmProject) { js { browser() } }

        jsBrowser.assertNoDiagnostics(KotlinToolingDiagnostics.SharedNpmProjectEcosystemPluginMissing)
        assertNull(
            rootWithoutSharedNpmProject.configurations.findByName(KotlinWebPlatformType.JS.npmSharedDependenciesConfigurationName),
            "Without Preview, KGP must not apply the shared npm project plugin",
        )
    }

    @Test
    fun `with the registry the root project's own reports are collected once`() {
        val rootProject = buildProjectWithMPP(
            projectBuilder = { withName("root-with-js") },
            preApplyCode = {
                KotlinSharedNpmProjectsRegistry.registerForSettings(gradle)
                plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
            },
        ) {
            kotlin { js { browser() } }
        }.evaluate()
        val jsBrowser = subproject("js-browser", parent = rootProject) { js { browser() } }

        assertEquals(
            reportFiles(KotlinPlatformType.js, rootProject, jsBrowser),
            resolvedJsReportArtifacts(rootProject),
        )
    }

    @Test
    fun `with Preview and without the settings plugin the root project applies the shared npm project to itself`() {
        val rootProject = buildProjectWithMPP(
            projectBuilder = { withName("root-preview-with-js") },
            preApplyCode = { enableWebIsolatedProjectsSupportPreview() },
        ) {
            kotlin { js { browser() } }
        }.evaluate()

        assertEquals(
            listOf("kotlinJsSetupSharedNpmProject", "kotlinWasmJsSetupSharedNpmProject"),
            rootProject.tasks.names.filter { it.endsWith("SetupSharedNpmProject") }.sorted(),
        )
        rootProject.assertContainsDiagnostic(KotlinToolingDiagnostics.SharedNpmProjectEcosystemPluginMissing(isolatedProjectsEnabled = false))
        assertEquals(
            reportFiles(KotlinPlatformType.js, rootProject),
            resolvedJsReportArtifacts(rootProject),
        )
    }

    @Test
    fun `with Preview and without the settings plugin the root project collects the other projects and warns`() {
        val rootProject = buildProject(projectBuilder = { withName("root-preview") }) {
            enableWebIsolatedProjectsSupportPreview()
        }
        val jsBrowser = subproject("js-browser", parent = rootProject, webIsolatedProjectsSupportPreview = true) {
            js { browser() }
        }
        val wasmJsBrowser = subproject("wasm-js-browser", parent = rootProject, webIsolatedProjectsSupportPreview = true) {
            wasmJs { browser() }
        }
        subproject("jvm", parent = rootProject, webIsolatedProjectsSupportPreview = true) { jvm() }

        assertEquals(
            reportFiles(KotlinPlatformType.js, jsBrowser),
            resolvedFiles("kotlinNpmDependenciesReportJsResolver", rootProject),
        )
        assertEquals(
            reportFiles(KotlinPlatformType.wasm, wasmJsBrowser),
            resolvedFiles("kotlinNpmDependenciesReportWasmJsResolver", rootProject),
        )
        // Reported once per build, by the first project that needs the shared npm project.
        jsBrowser.assertContainsDiagnostic(KotlinToolingDiagnostics.SharedNpmProjectEcosystemPluginMissing(isolatedProjectsEnabled = false))
        wasmJsBrowser.assertNoDiagnostics(KotlinToolingDiagnostics.SharedNpmProjectEcosystemPluginMissing)
        assertEquals(
            listOf(KotlinSharedNpmProjectsRegistry.FALLBACK_SERVICE_NAME),
            rootProject.gradle.sharedServices.registrations.names.filter { it.startsWith("KotlinSharedNpmProjectsRegistry") },
            "Without the settings plugin, KGP registers the fallback registry",
        )
    }

    @Test
    fun `with Preview and without the settings plugin only the root project gets the shared npm project`() {
        val rootProject = buildProject(projectBuilder = { withName("root-preview") }) {
            enableWebIsolatedProjectsSupportPreview()
        }
        subproject("js-browser", parent = rootProject, webIsolatedProjectsSupportPreview = true) { js { browser() } }
        subproject("wasm-js-browser", parent = rootProject, webIsolatedProjectsSupportPreview = true) { wasmJs { browser() } }
        subproject("jvm", parent = rootProject, webIsolatedProjectsSupportPreview = true) { jvm() }

        assertEquals(
            listOf(":kotlinJsSetupSharedNpmProject", ":kotlinWasmJsSetupSharedNpmProject"),
            rootProject.allprojects.flatMap { it.tasks }
                .filterIsInstance<KotlinSetupSharedNpmProjectTask>()
                .map { it.path }
                .sorted(),
            "Without the settings plugin, KGP applies the shared npm project only to the root project",
        )
    }

    @Test
    fun `without the settings plugin only the declared projects are collected`() {
        val project = buildProject(projectBuilder = { withName("root-without-settings-plugin") }) {
            plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
        }
        val jsBrowser = subproject("js-browser", parent = project) {
            js { browser() }
        }
        val wasmJsBrowser = subproject("wasm-js-browser", parent = project) {
            wasmJs { browser() }
        }
        subproject("undeclared", parent = project) {
            js { nodejs() }
            wasmJs { nodejs() }
        }
        project.dependencies.kotlinNpmSharedDependenciesJs(jsBrowser.path)
        project.dependencies.kotlinNpmSharedDependenciesWasmJs(wasmJsBrowser.path)

        assertEquals(
            reportFiles(KotlinPlatformType.js, jsBrowser),
            resolvedFiles("kotlinNpmDependenciesReportJsResolver", project),
        )
        assertEquals(
            reportFiles(KotlinPlatformType.wasm, wasmJsBrowser),
            resolvedFiles("kotlinNpmDependenciesReportWasmJsResolver", project),
        )
    }

    @Test
    fun `declaring a project that is also in the registry collects it once`() {
        val jsBrowser = subproject("js-browser") {
            js { browser() }
        }
        root.dependencies.kotlinNpmSharedDependenciesJs(jsBrowser.path)

        assertEquals(
            reportFiles(KotlinPlatformType.js, jsBrowser),
            resolvedJsReportArtifacts(),
        )
    }

    /**
     * Simulates the registry being loaded by another classloader than this project's KGP (KT-91869):
     * the settings registration exists, but its service is not a [KotlinSharedNpmProjectsRegistry] of this KGP.
     */
    @Test
    fun `a settings registry of another class is ignored`() {
        val rootProject = buildProject(projectBuilder = { withName("root-foreign-registry") }) {
            enableWebIsolatedProjectsSupportPreview()
            gradle.sharedServices.registerIfAbsent(
                KotlinSharedNpmProjectsRegistry.SETTINGS_SERVICE_NAME,
                UnknownKotlinSharedNpmProjectsRegistry::class.java,
            ) {}
            plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
        }
        val jsBrowser = subproject("js-browser", parent = rootProject, webIsolatedProjectsSupportPreview = true) {
            js { browser() }
        }

        assertEquals(
            emptyList(),
            resolvedFiles("kotlinNpmDependenciesReportJsResolver", rootProject),
            "The project is not collected through a registry of another class",
        )
        // The settings registration exists, so KGP does not fall back to applying the shared npm project itself.
        jsBrowser.assertNoDiagnostics(KotlinToolingDiagnostics.SharedNpmProjectEcosystemPluginMissing)
    }

    companion object {
        abstract class UnknownKotlinSharedNpmProjectsRegistry : BuildService<BuildServiceParameters.None>

        private fun Project.enableWebIsolatedProjectsSupportPreview() {
            propertiesExtension.set(PropertiesProvider.PropertyNames.KOTLIN_WEB_ISOLATED_PROJECTS_SUPPORT, "Preview")
        }

        private fun DependencyHandler.kotlinNpmSharedDependenciesJs(projectPath: String) {
            add("kotlinNpmSharedDependenciesJs", project(projectPath))
        }

        private fun DependencyHandler.kotlinNpmSharedDependenciesWasmJs(projectPath: String) {
            add("kotlinNpmSharedDependenciesWasmJs", project(projectPath))
        }

    }
}
