/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.jetbrains.kotlin.buildtools.nativehost.KotlinNativeHost
import org.jetbrains.kotlin.gradle.plugin.mpp.isSupportedMacOs
import org.gradle.api.InvalidUserCodeException
import org.gradle.api.InvalidUserDataException
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.provider.ProviderConvertible
import org.gradle.api.tasks.Sync
import org.gradle.api.internal.project.ProjectInternal
import org.gradle.testfixtures.ProjectBuilder
import org.jetbrains.kotlin.gradle.dependencyResolutionTests.configureRepositoriesForTests
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.multiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.diagnostics.ExecutionTimeDiagnostic
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.diagnostics.ToolingDiagnosticFactory
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.EmbedSwiftExportForXcodeTask
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.internal.SwiftExportedModule
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.internal.SwiftExportedModuleMode
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.internal.validateSwiftExportModuleIdentifier as validateSwiftExportModuleIdentifierAtTaskTime
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.internal.validateSwiftExportModuleName as validateSwiftExportModuleNameForConfiguration
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.internal.validateSwiftExportModuleName as validateSwiftExportModuleNameAtTaskTime
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.SwiftPackagePlatform
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.swiftPackagePlatforms
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.tasks.AssembleSwiftPackageBinary
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.tasks.GenerateSPMPackageFromSwiftExport
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.tasks.SwiftExportTask
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftimport.SwiftPMImportExtension
import org.jetbrains.kotlin.gradle.plugin.mpp.export.SwiftExportConfigurationDsl
import org.jetbrains.kotlin.gradle.plugin.mpp.export.SwiftExportVisibility
import org.jetbrains.kotlin.gradle.plugin.mpp.export.internal.SwiftExportDeclaredModuleOptions
import org.jetbrains.kotlin.gradle.plugin.mpp.export.internal.SwiftExportDependencySelector
import org.jetbrains.kotlin.gradle.plugin.mpp.export.internal.SwiftExportMetadata
import org.jetbrains.kotlin.gradle.plugin.mpp.export.tasks.SerializeSwiftExportMetadata
import org.jetbrains.kotlin.gradle.plugin.mpp.export.tasks.locateOrRegisterSwiftExportMetadataTaskAndConsumableConfiguration
import org.jetbrains.kotlin.gradle.unitTests.utils.applyEmbedAndSignEnvironment
import org.jetbrains.kotlin.gradle.util.*
import org.jetbrains.kotlin.gradle.util.EMBED_SWIFT_EXPORT_TASK_NAME
import org.jetbrains.kotlin.gradle.util.assertContainsDiagnostic
import org.jetbrains.kotlin.gradle.util.assertNoDiagnostics
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.exportDslProject
import org.jetbrains.kotlin.gradle.util.exportExtension
import org.jetbrains.kotlin.gradle.util.kotlin
import org.jetbrains.kotlin.gradle.util.legacySwiftExportExtension
import org.jetbrains.kotlin.konan.target.Family
import org.jetbrains.kotlin.konan.target.KonanTarget
import org.jetbrains.kotlin.utils.mapToSetOrEmpty
import org.junit.jupiter.api.Assumptions
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.fail
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ExportExtensionUnitTests {

    @Test
    fun `reserved swift module names are reported case-insensitively during configuration`() {
        val project = buildProjectWithMPP()
        val reservedModuleNames = listOf(
            "ExportedKotlinPackages",
            "KotlinRuntimeSupport",
            "KotlinRuntime",
            "KotlinCoroutineSupport",
        )

        (reservedModuleNames + reservedModuleNames.map { it.lowercase() }).forEach { moduleName ->
            project.validateSwiftExportModuleNameForConfiguration(moduleName, project.path)
            project.assertContainsDiagnostic(KotlinToolingDiagnostics.SwiftExportReservedModuleName(moduleName, project.path))
        }
    }

    @Test
    fun `reserved swift module names are fatal during task-time validation while similar names are allowed`() {
        val reservedModuleNames = listOf(
            "ExportedKotlinPackages",
            "KotlinRuntimeSupport",
            "KotlinRuntime",
            "KotlinCoroutineSupport",
        )
        val similarModuleNames = reservedModuleNames.map { "${it}Extra" } + "Shared"

        (reservedModuleNames + reservedModuleNames.map { it.lowercase() }).forEach { moduleName ->
            val diagnostics = mutableListOf<ExecutionTimeDiagnostic>()
            validateSwiftExportModuleNameAtTaskTime(moduleName, "test module", reportDiagnostic = diagnostics::add)
            assertEquals(
                listOf(KotlinToolingDiagnostics.SwiftExportReservedModuleNameAtExecution(moduleName, "test module")),
                diagnostics,
            )
        }

        similarModuleNames.forEach { moduleName ->
            val diagnostics = mutableListOf<ExecutionTimeDiagnostic>()
            validateSwiftExportModuleNameAtTaskTime(moduleName, "test module", reportDiagnostic = diagnostics::add)
            assertEquals(emptyList(), diagnostics)
        }
    }

    @Test
    fun `an invalid module identifier is fatal during task-time validation while valid identifiers are allowed`() {
        val invalidModuleNames = listOf("1Shared", "Shared-Module", "Shared.Module")
        // 'KotlinRuntime' is reserved but still a valid identifier: rejecting it is up to the other validation.
        val validModuleNames = listOf("Shared", "_Private", "Shared2", "KotlinRuntime")

        invalidModuleNames.forEach { moduleName ->
            val diagnostics = mutableListOf<ExecutionTimeDiagnostic>()
            validateSwiftExportModuleIdentifierAtTaskTime(moduleName, "test module", reportDiagnostic = diagnostics::add)
            assertEquals(
                listOf(KotlinToolingDiagnostics.SwiftExportInvalidModuleNameAtExecution(moduleName, "test module")),
                diagnostics,
            )
        }

        validModuleNames.forEach { moduleName ->
            val diagnostics = mutableListOf<ExecutionTimeDiagnostic>()
            validateSwiftExportModuleIdentifierAtTaskTime(moduleName, "test module", reportDiagnostic = diagnostics::add)
            assertEquals(emptyList(), diagnostics)
        }
    }

    @Test
    fun `test export extension is registered on the multiplatform extension`() {
        val project = buildProjectWithMPP()
        assertNotNull(project.exportExtension)
    }

    @Test
    fun `test swift export configuration is readable from the dsl`() {
        val project = buildProjectWithMPP()
        project.exportExtension.swift {
            moduleName.set("Shared")
            rootPackage.set("com.example.shared")
        }

        val configuration = project.exportExtension.swiftExportConfiguration
        assertEquals("Shared", configuration.moduleName.get())
        assertEquals("com.example.shared", configuration.rootPackage.get())
    }

    @Test
    fun `test xcode integration is not activated without an explicit call`() {
        val project = buildProjectWithMPP()
        project.exportExtension.swift {
            moduleName.set("Shared")
        }

        assertNull(project.exportExtension.swiftExportConfiguration.activatedXcodeIntegration)
    }

    @Test
    fun `test xcode integration is activated without a configuration block`() {
        val project = buildProjectWithMPP()
        project.exportExtension.swift {
            xcodeIntegration()
        }

        val integration = assertNotNull(project.exportExtension.swiftExportConfiguration.activatedXcodeIntegration)
        assertEquals(emptyMap(), integration.settings.get())
    }

    @Test
    fun `test xcode integration settings are readable from the configuration`() {
        val project = buildProjectWithMPP()
        project.exportExtension.swift {
            xcodeIntegration {
                settings.put("key", "value")
            }
        }

        val integration = assertNotNull(project.exportExtension.swiftExportConfiguration.activatedXcodeIntegration)
        assertEquals(mapOf("key" to "value"), integration.settings.get())
    }

    // KT-91395
    @Test
    fun `test xcode integration is configurable with a groovy closure`() {
        val project = buildProjectWithMPP()
        val script = project.file("export.gradle")
        script.writeText(
            """
            kotlin {
                export {
                    swift {
                        xcodeIntegration {
                            settings.put("key", "value")
                        }
                    }
                }
            }
            """.trimIndent()
        )
        project.apply(mapOf("from" to script))

        val integration = assertNotNull(project.exportExtension.swiftExportConfiguration.activatedXcodeIntegration)
        assertEquals(mapOf("key" to "value"), integration.settings.get())
    }

    @Test
    fun `test swift package integration is configurable with a groovy closure`() {
        val project = buildProjectWithMPP()
        val script = project.file("export.gradle")
        script.writeText(
            """
            kotlin {
                export {
                    swift {
                        swiftPackageIntegration {
                            configure("org.example:bar:1.0") {
                                moduleName.set("Bar")
                            }
                        }
                    }
                }
            }
            """.trimIndent()
        )
        project.apply(mapOf("from" to script))

        val integration = assertNotNull(project.exportExtension.swiftExportConfiguration.activatedSwiftPackageIntegration)
        assertEquals(
            mapOf<SwiftExportDependencySelector, SwiftExportDeclaredModuleOptions>(
                SwiftExportDependencySelector.Module("org.example", "bar") to
                        SwiftExportDeclaredModuleOptions(moduleName = "Bar", rootPackage = null)
            ),
            integration.dependencyOverrides.get(),
        )
    }

    @Test
    fun `test repeated xcode integration calls configure the same integration`() {
        val project = buildProjectWithMPP()
        project.exportExtension.swift {
            xcodeIntegration {
                settings.put("first", "1")
            }
        }

        val integration = assertNotNull(project.exportExtension.swiftExportConfiguration.activatedXcodeIntegration)

        project.exportExtension.swift {
            xcodeIntegration()
            xcodeIntegration {
                settings.put("second", "2")
            }
        }

        assertSame(integration, project.exportExtension.swiftExportConfiguration.activatedXcodeIntegration)
        assertEquals(mapOf("first" to "1", "second" to "2"), integration.settings.get())
    }

    @Test
    fun `test swift package integration is not activated without an explicit call`() {
        val project = buildProjectWithMPP()
        project.exportExtension.swift {
            moduleName.set("Shared")
        }

        assertNull(project.exportExtension.swiftExportConfiguration.activatedSwiftPackageIntegration)
    }

    @Test
    fun `test repeated swift package integration calls configure the same integration`() {
        val project = buildProjectWithMPP()
        project.exportExtension.swift {
            swiftPackageIntegration { }
        }

        val integration = assertNotNull(project.exportExtension.swiftExportConfiguration.activatedSwiftPackageIntegration)

        val packageDirectory = project.layout.projectDirectory.dir("iosApp/SharedPackage")
        project.exportExtension.swift {
            swiftPackageIntegration {
                outputDirectory.set(packageDirectory)
            }
        }

        assertSame(integration, project.exportExtension.swiftExportConfiguration.activatedSwiftPackageIntegration)
        assertEquals(packageDirectory.asFile, integration.outputDirectory.get().asFile)
    }

    @Test
    fun `test swift package integration does not activate the xcode integration`() {
        val project = buildProjectWithMPP()
        project.exportExtension.swift {
            swiftPackageIntegration { }
        }

        assertNull(project.exportExtension.swiftExportConfiguration.activatedXcodeIntegration)
    }

    @Test
    fun `dependency overrides are readable from the dsl`() {
        val project = buildProjectWithMPP()
        project.exportExtension.swift {
            xcodeIntegration {
                configure("org.example:foo:1.0") {
                    moduleName.set("FooBar")
                    rootPackage.set("org.example.foo")
                }
            }
        }

        val integration = assertNotNull(project.exportExtension.swiftExportConfiguration.activatedXcodeIntegration)
        assertEquals(
            mapOf<SwiftExportDependencySelector, SwiftExportDeclaredModuleOptions>(
                SwiftExportDependencySelector.Module("org.example", "foo") to
                        SwiftExportDeclaredModuleOptions(moduleName = "FooBar", rootPackage = "org.example.foo")
            ),
            integration.dependencyOverrides.get(),
        )
    }

    @Test
    fun `repeated configure calls follow normal gradle property semantics`() {
        val project = buildProjectWithMPP()
        project.exportExtension.swift {
            xcodeIntegration {
                configure("org.example:foo:1.0") {
                    moduleName.set("First")
                    rootPackage.set("org.example.first")
                }
                configure("org.example:foo:1.0") {
                    moduleName.set("Second")
                }
            }
        }

        val integration = assertNotNull(project.exportExtension.swiftExportConfiguration.activatedXcodeIntegration)
        assertEquals(
            mapOf<SwiftExportDependencySelector, SwiftExportDeclaredModuleOptions>(
                SwiftExportDependencySelector.Module("org.example", "foo") to
                        SwiftExportDeclaredModuleOptions(moduleName = "Second", rootPackage = "org.example.first")
            ),
            integration.dependencyOverrides.get(),
        )
    }

    @Test
    fun `different notations for the same component collapse into one override`() {
        val project = buildProjectWithMPP()
        project.exportExtension.swift {
            xcodeIntegration {
                configure("org.example:foo:1.0") { moduleName.set("FromCoordinates") }
                configure(project.provider { project.dependencies.create("org.example:foo:2.5") }) {
                    rootPackage.set("org.example.foo")
                }
            }
        }

        val integration = assertNotNull(project.exportExtension.swiftExportConfiguration.activatedXcodeIntegration)
        assertEquals(
            mapOf<SwiftExportDependencySelector, SwiftExportDeclaredModuleOptions>(
                SwiftExportDependencySelector.Module("org.example", "foo") to
                        SwiftExportDeclaredModuleOptions(moduleName = "FromCoordinates", rootPackage = "org.example.foo")
            ),
            integration.dependencyOverrides.get(),
        )
    }

    @Test
    fun `a project dependency override is keyed by project path`() {
        val root = buildProjectWithMPP()
        buildProjectWithMPP(projectBuilder = { withParent(root); withName("sub") })
        root.exportExtension.swift {
            xcodeIntegration {
                configure(root.dependencies.project(mapOf("path" to ":sub"))) { moduleName.set("Sub") }
            }
        }

        val integration = assertNotNull(root.exportExtension.swiftExportConfiguration.activatedXcodeIntegration)
        assertEquals(
            mapOf<SwiftExportDependencySelector, SwiftExportDeclaredModuleOptions>(
                SwiftExportDependencySelector.ProjectPath(":sub") to
                        SwiftExportDeclaredModuleOptions(moduleName = "Sub", rootPackage = null)
            ),
            integration.dependencyOverrides.get(),
        )
    }

    @Test
    fun `a notation that cannot be converted is rejected at the configure call site`() {
        val project = buildProjectWithMPP()

        assertFailsWith<InvalidUserDataException> {
            project.exportExtension.swift {
                xcodeIntegration {
                    configure(":no-group") { moduleName.set("NoGroup") }
                }
            }
        }
    }

    @Test
    fun `a provider notation is not realized while configuring`() {
        val project = buildProjectWithMPP()
        var realized = false
        project.exportExtension.swift {
            xcodeIntegration {
                configure(project.provider { realized = true; "org.example:foo:1.0" }) { moduleName.set("Foo") }
            }
        }

        assertFalse(realized)
        val integration = assertNotNull(project.exportExtension.swiftExportConfiguration.activatedXcodeIntegration)
        assertEquals(
            setOf(SwiftExportDependencySelector.Module("org.example", "foo")),
            integration.dependencyOverrides.get().keys,
        )
        assertTrue(realized)
    }

    @Test
    fun `a provider convertible notation is accepted and stays lazy`() {
        val project = buildProjectWithMPP()
        var realized = false
        // A version catalog alias with nested aliases is generated as a ProviderConvertible, not a Provider.
        val notation = ProviderConvertible {
            project.provider { realized = true; project.dependencies.create("org.example:foo:1.0") }
        }
        project.exportExtension.swift {
            xcodeIntegration {
                configure(notation) { moduleName.set("Foo") }
            }
        }

        assertFalse(realized)
        val integration = assertNotNull(project.exportExtension.swiftExportConfiguration.activatedXcodeIntegration)
        assertEquals(
            setOf(SwiftExportDependencySelector.Module("org.example", "foo")),
            integration.dependencyOverrides.get().keys,
        )
        assertTrue(realized)
    }

    @Test
    fun `dependency overrides are not published`() {
        val project = buildProjectWithMPP()
        project.exportExtension.swift {
            moduleName.set("Shared")
            xcodeIntegration {
                configure("org.example:foo:1.0") {
                    moduleName.set("FooBar")
                    rootPackage.set("org.example.foo")
                }
            }
        }

        project.locateOrRegisterSwiftExportMetadataTaskAndConsumableConfiguration(
            project.exportExtension.swiftExportConfiguration
        )

        val serializeTask = project.tasks.withType(SerializeSwiftExportMetadata::class.java).single()
        assertEquals(
            SwiftExportMetadata(moduleName = "Shared", rootPackage = null),
            serializeTask.swiftExportMetadata(),
        )
    }
}

class ExportExtensionXcodeIntegrationTests {

    @BeforeTest
    fun runOnMacOSOnly() {
        Assumptions.assumeTrue(KotlinNativeHost.current().isSupportedMacOs, "macOS host required for this test")
    }

    @Test
    fun `test embed task is registered when the xcode integration is activated`() {
        val project = exportDslProject {
            exportExtension.swift {
                moduleName.set("Shared")
                xcodeIntegration()
            }
        }

        assertNotNull(project.tasks.findByName(EMBED_SWIFT_EXPORT_TASK_NAME))
    }

    @Test
    fun `test embed task is not registered when the export dsl is used without the xcode integration`() {
        val project = exportDslProject {
            exportExtension.swift {
                moduleName.set("Shared")
            }
        }

        assertNull(project.tasks.findByName(EMBED_SWIFT_EXPORT_TASK_NAME))
    }

    @Test
    fun `test embed task is registered when the export dsl is not used at all`() {
        val project = exportDslProject()

        assertNotNull(project.tasks.findByName(EMBED_SWIFT_EXPORT_TASK_NAME))
    }

    @Test
    fun `test xcode integration settings reach the swift export task`() {
        val project = exportDslProject(withXcodeEnvironment = true) {
            exportExtension.swift {
                moduleName.set("Shared")
                xcodeIntegration {
                    settings.put("SWIFT_EXPORT_CUSTOM_SETTING", "CUSTOM_VALUE")
                }
            }
        }

        val swiftExportTask = assertIs<SwiftExportTask>(project.tasks.findByName("iosSimulatorArm64SwiftExport"))
        assertEquals(
            mapOf("SWIFT_EXPORT_CUSTOM_SETTING" to "CUSTOM_VALUE"),
            swiftExportTask.parameters.swiftExportSettings.get(),
        )
    }

    @Test
    fun `test xcode integration dependency overrides reach the swift export task`() {
        val project = exportDslProject(
            withXcodeEnvironment = true,
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            }
        ) {
            exportExtension.swift {
                moduleName.set("Shared")
                xcodeIntegration {
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0") {
                        moduleName.set("OverriddenByteString")
                    }
                }
            }
        }

        val swiftExportTask = assertIs<SwiftExportTask>(project.tasks.findByName("iosSimulatorArm64SwiftExport"))
        val overriddenModuleNames = swiftExportTask.dependencyOptionsOverrides.get().values.map { it.moduleName }
        assertEquals(listOf<String?>("OverriddenByteString"), overriddenModuleNames)
    }

    @Test
    fun `test the xcode integration can be activated after the module is configured`() {
        val project = exportDslProject {
            exportExtension.swift {
                moduleName.set("Shared")
            }
            exportExtension.swift {
                xcodeIntegration()
            }
        }

        assertNotNull(project.tasks.findByName(EMBED_SWIFT_EXPORT_TASK_NAME))
    }

    @Test
    fun `test the xcode integration can be activated before the targets are declared`() {
        val project = buildProjectWithMPP(
            preApplyCode = { configureRepositoriesForTests() },
            code = {
                exportExtension.swift {
                    xcodeIntegration()
                }
                kotlin { iosSimulatorArm64() }
                exportExtension.swift {
                    moduleName.set("Shared")
                }
            }
        ).also { it.evaluate() }

        assertNotNull(project.tasks.findByName(EMBED_SWIFT_EXPORT_TASK_NAME))
    }

    @Test
    fun `test the pipeline is registered for an activated project in the xcode environment`() {
        val project = exportDslProject(withXcodeEnvironment = true) {
            exportExtension.swift {
                xcodeIntegration()
            }
        }

        assertIs<EmbedSwiftExportForXcodeTask>(project.tasks.findByName(EMBED_SWIFT_EXPORT_TASK_NAME))
        assertNotNull(project.tasks.findByName("iosSimulatorArm64SwiftExport"))
    }

    @Test
    fun `test the pipeline is not registered for a project that opted out of the xcode integration`() {
        val project = exportDslProject(withXcodeEnvironment = true) {
            exportExtension.swift {
                moduleName.set("Shared")
            }
        }

        assertNull(project.tasks.findByName(EMBED_SWIFT_EXPORT_TASK_NAME))
        assertNull(project.tasks.findByName("iosSimulatorArm64SwiftExport"))
    }

    @Test
    @Suppress("DEPRECATION") // Exercises the deprecated legacy Swift Export DSL on purpose.
    fun `test embed task is registered when the legacy swift export dsl is used`() {
        val project = exportDslProject {
            kotlin {
                swiftExport {
                    moduleName.set("Legacy")
                }
            }
        }

        assertNotNull(project.tasks.findByName(EMBED_SWIFT_EXPORT_TASK_NAME))
    }

    @Test
    @Suppress("DEPRECATION") // Exercises the deprecated legacy Swift Export DSL on purpose.
    fun `test configuring both dsls reports a conflict and keeps the export dsl precedence`() {
        val project = exportDslProject {
            kotlin {
                swiftExport {
                    moduleName.set("Legacy")
                }
            }
            exportExtension.swift {
                moduleName.set("Shared")
            }
        }

        project.assertContainsDiagnostic(KotlinToolingDiagnostics.ConflictingSwiftExportDsls)
        assertNull(project.tasks.findByName(EMBED_SWIFT_EXPORT_TASK_NAME))
    }

    @Test
    fun `test visibility declared through the block is recorded`() {
        val project = exportDslProject {
            exportExtension.swift {
                xcodeIntegration {
                    configure("org.example:lib:1.0") {
                        visibility.set(SwiftExportVisibility.HIDDEN)
                    }
                }
            }
        }

        assertEquals(
            mapOf<SwiftExportDependencySelector, SwiftExportVisibility?>(
                SwiftExportDependencySelector.Module("org.example", "lib") to SwiftExportVisibility.HIDDEN,
            ),
            project.declaredVisibilities(),
        )
    }

    @Test
    fun `test the shorthand records the same visibility as the block`() {
        val project = exportDslProject {
            exportExtension.swift {
                xcodeIntegration {
                    configure("org.example:lib:1.0", SwiftExportVisibility.EXPOSED)
                }
            }
        }

        assertEquals(
            mapOf<SwiftExportDependencySelector, SwiftExportVisibility?>(
                SwiftExportDependencySelector.Module("org.example", "lib") to SwiftExportVisibility.EXPOSED,
            ),
            project.declaredVisibilities(),
        )
    }

    @Test
    fun `test a later call wins per property, so visibility and module name merge independently`() {
        val project = exportDslProject {
            exportExtension.swift {
                xcodeIntegration {
                    configure("org.example:lib:1.0") {
                        moduleName.set("Lib")
                        visibility.set(SwiftExportVisibility.EXPOSED)
                    }
                    configure("org.example:lib:1.0") {
                        visibility.set(SwiftExportVisibility.HIDDEN)
                    }
                }
            }
        }

        val selector = SwiftExportDependencySelector.Module("org.example", "lib")
        val options = assertNotNull(project.declaredOverrides()[selector])
        assertEquals(SwiftExportVisibility.HIDDEN, options.visibility)
        assertEquals("Lib", options.moduleName)
    }

    @Test
    fun `test an override that declares no visibility records null`() {
        val project = exportDslProject {
            exportExtension.swift {
                xcodeIntegration {
                    configure("org.example:lib:1.0") {
                        moduleName.set("Lib")
                    }
                }
            }
        }

        val selector = SwiftExportDependencySelector.Module("org.example", "lib")
        assertNull(assertNotNull(project.declaredOverrides()[selector]).visibility)
    }

    @Test
    fun `test the shorthand accepts a project dependency`() {
        val project = exportDslProject {
            exportExtension.swift {
                xcodeIntegration {
                    configure(dependencies.project(mapOf("path" to ":")), SwiftExportVisibility.HIDDEN)
                }
            }
        }

        assertEquals(
            mapOf<SwiftExportDependencySelector, SwiftExportVisibility?>(
                SwiftExportDependencySelector.ProjectPath(":") to SwiftExportVisibility.HIDDEN,
            ),
            project.declaredVisibilities(),
        )
    }

    @Test
    fun `test the shorthand accepts a dependency provider, as a version catalog accessor is`() {
        val project = exportDslProject {
            // Same lazy path a version catalog accessor (a Provider<MinimalExternalModuleDependency>) takes.
            exportExtension.swift {
                xcodeIntegration {
                    configure(
                        provider { dependencies.create("org.example:lib:1.0") },
                        SwiftExportVisibility.HIDDEN,
                    )
                }
            }
        }

        assertEquals(
            mapOf<SwiftExportDependencySelector, SwiftExportVisibility?>(
                SwiftExportDependencySelector.Module("org.example", "lib") to SwiftExportVisibility.HIDDEN,
            ),
            project.declaredVisibilities(),
        )
    }

    private fun Project.declaredOverrides(): Map<SwiftExportDependencySelector, SwiftExportDeclaredModuleOptions> =
        assertNotNull(
            exportExtension.swiftExportConfiguration.activatedXcodeIntegration,
            "Expected the Xcode integration to have been activated"
        ).dependencyOverrides.get()

    private fun Project.declaredVisibilities(): Map<SwiftExportDependencySelector, SwiftExportVisibility?> =
        declaredOverrides().mapValues { (_, options) -> options.visibility }
}

class LegacySwiftExportDslDiagnosticsTests {

    @Test
    fun `test no diagnostics are reported when neither dsl is used`() {
        val project = legacyDslProject { }

        project.assertNoDiagnostics(KotlinToolingDiagnostics.DeprecatedSwiftExportDsl)
        project.assertNoDiagnostics(KotlinToolingDiagnostics.ConflictingSwiftExportDsls)
    }

    @Test
    fun `test no diagnostics are reported when only the export dsl is used`() {
        val project = legacyDslProject {
            exportExtension.swift {
                moduleName.set("Shared")
            }
        }

        project.assertNoDiagnostics(KotlinToolingDiagnostics.DeprecatedSwiftExportDsl)
        project.assertNoDiagnostics(KotlinToolingDiagnostics.ConflictingSwiftExportDsls)
    }

    @Test
    fun `test the deprecation is reported when only the legacy dsl is used`() {
        val project = legacyDslProject {
            legacySwiftExportExtension.moduleName.set("Legacy")
        }

        project.assertContainsDiagnostic(KotlinToolingDiagnostics.DeprecatedSwiftExportDsl)
        project.assertNoDiagnostics(KotlinToolingDiagnostics.ConflictingSwiftExportDsls)
    }

    @Test
    fun `test a reserved module name is reported when configured with the legacy dsl`() {
        val project = legacyDslProject {
            legacySwiftExportExtension.moduleName.set("KotlinRuntime")
        }

        project.assertContainsDiagnostic(
            KotlinToolingDiagnostics.SwiftExportReservedModuleName("KotlinRuntime", project.path)
        )
    }

    @Test
    fun `test the conflict is reported when both dsls are used`() {
        val project = legacyDslProject {
            legacySwiftExportExtension.moduleName.set("Legacy")
            exportExtension.swift {
                moduleName.set("Shared")
            }
        }

        project.assertContainsDiagnostic(KotlinToolingDiagnostics.ConflictingSwiftExportDsls)
        project.assertNoDiagnostics(KotlinToolingDiagnostics.DeprecatedSwiftExportDsl)
    }

    @Test
    fun `test the conflict is reported regardless of the dsl call order`() {
        val project = legacyDslProject {
            exportExtension.swift {
                xcodeIntegration()
            }
            legacySwiftExportExtension.moduleName.set("Legacy")
        }

        project.assertContainsDiagnostic(KotlinToolingDiagnostics.ConflictingSwiftExportDsls)
        project.assertNoDiagnostics(KotlinToolingDiagnostics.DeprecatedSwiftExportDsl)
    }

    @Test
    fun `test the deprecation is reported when the legacy dsl is configured before the targets`() {
        val project = buildProjectWithMPP(
            code = {
                legacySwiftExportExtension.moduleName.set("Legacy")
                kotlin { jvm() }
            }
        ).also { it.evaluate() }

        project.assertContainsDiagnostic(KotlinToolingDiagnostics.DeprecatedSwiftExportDsl)
        project.assertNoDiagnostics(KotlinToolingDiagnostics.ConflictingSwiftExportDsls)
    }

    @Test
    @Suppress("DEPRECATION") // Exercises the deprecated legacy Swift Export DSL on purpose.
    fun `test the deprecation is reported when the legacy dsl is used through the kotlin entry point`() {
        val project = legacyDslProject {
            kotlin {
                swiftExport()
            }
        }

        project.assertContainsDiagnostic(KotlinToolingDiagnostics.DeprecatedSwiftExportDsl)
    }

    /**
     * JVM-only so these tests stay host-independent: the diagnostics only depend on which DSL was
     * configured, and the Xcode wiring itself is only exercised for Apple targets, which needs macOS.
     */
    private fun legacyDslProject(configure: Project.() -> Unit): ProjectInternal =
        buildProjectWithMPP(
            code = {
                kotlin { jvm() }
                configure()
            }
        ).also { it.evaluate() }
}

class LegacySwiftExportDslDetectionTests {

    @Test
    fun `test the legacy dsl is not reported as configured on a fresh project`() {
        val project = buildProjectWithMPP()
        assertFalse(project.legacySwiftExportExtension.isConfigured)
    }

    @Test
    fun `test setting the module name marks the legacy dsl as configured`() {
        val project = buildProjectWithMPP()
        project.legacySwiftExportExtension.moduleName.set("Legacy")

        assertTrue(project.legacySwiftExportExtension.isConfigured)
    }

    @Test
    fun `test setting the flatten package marks the legacy dsl as configured`() {
        val project = buildProjectWithMPP()
        project.legacySwiftExportExtension.flattenPackage.set("com.example.legacy")

        assertTrue(project.legacySwiftExportExtension.isConfigured)
    }

    @Test
    fun `test configuring advanced parameters marks the legacy dsl as configured`() {
        val project = buildProjectWithMPP()
        project.legacySwiftExportExtension.configure {
            freeCompilerArgs.add("-Xbinary=bundleId=com.example")
        }

        assertTrue(project.legacySwiftExportExtension.isConfigured)
    }

    @Test
    fun `test configuring the link task marks the legacy dsl as configured`() {
        val project = buildProjectWithMPP()
        project.legacySwiftExportExtension.linkTask { }

        assertTrue(project.legacySwiftExportExtension.isConfigured)
    }

    @Test
    fun `test exporting a dependency marks the legacy dsl as configured`() {
        val project = buildProjectWithMPP()
        project.legacySwiftExportExtension.export("org.example:lib:1.0")

        assertTrue(project.legacySwiftExportExtension.isConfigured)
    }
}

class ExportExtensionSwiftExportTests {
    @BeforeTest
    fun runOnMacOSOnly() {
        Assumptions.assumeTrue(KotlinNativeHost.current().isSupportedMacOs, "macOS host required for this test")
    }

    @Test
    fun `invalid module name with hyphen is reported`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
            },
            swiftExport = {
                moduleName.set("Shared-S")
                rootPackage.set("com.example.shared")
            }
        )

        project.evaluate()

        project.realizeSwiftModules()
        project.assertContainsDiagnostic(
            KotlinToolingDiagnostics.SwiftExportInvalidModuleName("Shared-S", project.path)
        )
    }

    @Test
    fun `invalid module name that starts with digit is reported`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
            },
            swiftExport = {
                moduleName.set("123Shared")
                rootPackage.set("com.example.shared")
            }
        )

        project.evaluate()

        project.realizeSwiftModules()
        project.assertContainsDiagnostic(KotlinToolingDiagnostics.SwiftExportInvalidModuleName)
    }

    @Test
    fun `a reserved default root module name fails during swift export`() {
        val project = swiftExportProject(
            projectBuilder = { withName("kotlin-runtime") },
        )

        project.evaluate()

        project.assertRealizingSwiftModulesFailsWith(
            KotlinToolingDiagnostics.SwiftExportReservedModuleNameAtExecution(
                reservedModuleName = "KotlinRuntime",
                module = "the module being exported",
                integrationDsl = "xcodeIntegration",
            )
        )
    }

    @Test
    fun `direct external api dependency exported fully`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()

                sourceSets.commonMain.dependencies {
                    api("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            }
        )

        project.evaluate()

        val actualModules = project.realizeSwiftModules()

        val expectedModules = setOf(
            ExportedSwiftModuleForAssertion(
                moduleName = "OrgJetbrainsKotlinxKotlinxIoBytestring",
                artifactName = "kotlinx-io-bytestring-iosSimulatorArm64Main-0.7.0.klib",
                exportMode = SwiftExportedModuleMode.FULL
            ),
        )

        assertSetsEqual(
            expectedModules,
            actualModules.toModulesForAssertion(),
        )
    }

    @Test
    fun `direct external implementation dependency exported transitively`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()

                sourceSets.commonMain.dependencies {
                    implementation("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            }
        )

        project.evaluate()

        val actualModules = project.realizeSwiftModules()

        val expectedModules = setOf(
            ExportedSwiftModuleForAssertion(
                moduleName = "OrgJetbrainsKotlinxKotlinxIoBytestring",
                artifactName = "kotlinx-io-bytestring-iosSimulatorArm64Main-0.7.0.klib",
                exportMode = SwiftExportedModuleMode.TRANSITIVE
            ),
        )

        assertSetsEqual(
            expectedModules,
            actualModules.toModulesForAssertion(),
        )
    }

    @Test
    fun `direct project api dependency exported fully`() {
        val project = buildProject(
            projectBuilder = {
                withName("shared")
            },
            configureProject = {
                configureRepositoriesForTests()
            }
        )
        val projectDependency = project.subProject("subproject") {
            iosSimulatorArm64()
        }
        project.setupForSwiftExport(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api(projectDependency)
                }
            }
        )

        project.evaluate()
        projectDependency.evaluate()

        val actualModules = project.realizeSwiftModules()

        val expectedModules = setOf(
            ExportedSwiftModuleForAssertion(
                moduleName = "Subproject",
                artifactName = "subproject",
                exportMode = SwiftExportedModuleMode.FULL
            ),
        )

        assertSetsEqual(
            expectedModules,
            actualModules.toModulesForAssertion(),
        )
    }

    @Test
    fun `direct project implementation dependency exported transitively`() {
        val project = buildProject(
            projectBuilder = {
                withName("shared")
            },
            configureProject = {
                configureRepositoriesForTests()
            }
        )
        val projectDependency = project.subProject("subproject") {
            iosSimulatorArm64()
        }
        project.setupForSwiftExport(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    implementation(projectDependency)
                }
            }
        )

        project.evaluate()
        projectDependency.evaluate()

        val actualModules = project.realizeSwiftModules()

        val expectedModules = setOf(
            ExportedSwiftModuleForAssertion(
                moduleName = "SharedSubproject",
                artifactName = "subproject",
                exportMode = SwiftExportedModuleMode.TRANSITIVE
            ),
        )

        assertSetsEqual(
            expectedModules,
            actualModules.toModulesForAssertion(),
        )
    }

    @Test
    fun `direct project api dependency exported fully, its dependencies exported transitively`() {
        val project = buildProject(
            projectBuilder = {
                withName("shared")
            },
            configureProject = {
                configureRepositoriesForTests()
            }
        )
        val projectDependency = project.subProject("subproject") {
            iosSimulatorArm64()
            sourceSets.commonMain.dependencies {
                api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
                implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.6.2")
            }
        }
        project.setupForSwiftExport(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api(projectDependency)
                }
            }
        )

        project.evaluate()
        projectDependency.evaluate()

        val actualModules = project.realizeSwiftModules()

        val expectedModules = setOf(
            ExportedSwiftModuleForAssertion(
                moduleName = "OrgJetbrainsKotlinxAtomicfu",
                artifactName = "atomicfu.klib",
                exportMode = SwiftExportedModuleMode.TRANSITIVE
            ),
            ExportedSwiftModuleForAssertion(
                moduleName = "OrgJetbrainsKotlinxKotlinxCoroutinesCore",
                artifactName = "kotlinx-coroutines-core.klib",
                exportMode = SwiftExportedModuleMode.TRANSITIVE
            ),
            ExportedSwiftModuleForAssertion(
                moduleName = "OrgJetbrainsKotlinxKotlinxDatetime",
                artifactName = "kotlinx-datetime.klib",
                exportMode = SwiftExportedModuleMode.TRANSITIVE
            ),
            ExportedSwiftModuleForAssertion(
                moduleName = "OrgJetbrainsKotlinxKotlinxSerializationCore",
                artifactName = "kotlinx-serialization-core.klib",
                exportMode = SwiftExportedModuleMode.TRANSITIVE
            ),
            ExportedSwiftModuleForAssertion(
                moduleName = "Subproject",
                artifactName = "subproject",
                exportMode = SwiftExportedModuleMode.FULL
            ),
        )

        assertSetsEqual(
            expectedModules,
            actualModules.toModulesForAssertion(),
        )
    }

    @Test
    fun `jvm dependency is not exported`() {
        val project = swiftExportProject(
            projectBuilder = {
                withName("shared")
            },
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api("org.glassfish:jakarta.json:2.0.1")
                }
            }
        )

        project.evaluate()

        val actualModules = project.realizeSwiftModules()

        assertTrue(actualModules.isEmpty(), "No modules should be exported for JVM dependencies")
    }

    @Test
    fun `exporting transitive dependencies with different versions (dependency in subproject has greater version)`() {
        val project = buildProject(
            projectBuilder = {
                withName("shared")
            },
            configureProject = {
                configureRepositoriesForTests()
            }
        )
        val projectDependency = project.subProject("subproject") {
            iosSimulatorArm64()
            sourceSets.commonMain.dependencies {
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.0")
            }
        }
        project.setupForSwiftExport(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    implementation(projectDependency)
                    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
                }
            }
        )

        project.evaluate()
        projectDependency.evaluate()

        val actualModules = project.realizeSwiftModules()

        val expectedModules = setOf(
            ExportedSwiftModuleForAssertion(
                moduleName = "OrgJetbrainsKotlinxAtomicfu",
                artifactName = "atomicfu.klib",
                exportMode = SwiftExportedModuleMode.TRANSITIVE
            ),
            ExportedSwiftModuleForAssertion(
                moduleName = "OrgJetbrainsKotlinxKotlinxCoroutinesCore",
                artifactName = "kotlinx-coroutines-core-iosSimulatorArm64Main-1.10.0.klib",
                exportMode = SwiftExportedModuleMode.FULL
            ),
            ExportedSwiftModuleForAssertion(
                moduleName = "SharedSubproject",
                artifactName = "subproject",
                exportMode = SwiftExportedModuleMode.TRANSITIVE
            ),
        )

        assertSetsEqual(
            expectedModules,
            actualModules.toModulesForAssertion(),
        )
    }

    @Test
    fun `exporting transitive dependencies with different versions (dependency in subproject has lower version)`() {
        val project = buildProject(
            projectBuilder = {
                withName("shared")
            },
            configureProject = {
                configureRepositoriesForTests()
            }
        )
        val projectDependency = project.subProject("subproject") {
            iosSimulatorArm64()
            sourceSets.commonMain.dependencies {
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
            }
        }
        project.setupForSwiftExport(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    implementation(projectDependency)
                    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.0")
                }
            }
        )

        project.evaluate()
        projectDependency.evaluate()

        val actualModules = project.realizeSwiftModules()

        val expectedModules = setOf(
            ExportedSwiftModuleForAssertion(
                moduleName = "OrgJetbrainsKotlinxAtomicfu",
                artifactName = "atomicfu.klib",
                exportMode = SwiftExportedModuleMode.TRANSITIVE
            ),
            ExportedSwiftModuleForAssertion(
                moduleName = "OrgJetbrainsKotlinxKotlinxCoroutinesCore",
                artifactName = "kotlinx-coroutines-core-iosSimulatorArm64Main-1.10.0.klib",
                exportMode = SwiftExportedModuleMode.FULL
            ),
            ExportedSwiftModuleForAssertion(
                moduleName = "SharedSubproject",
                artifactName = "subproject",
                exportMode = SwiftExportedModuleMode.TRANSITIVE
            ),
        )

        assertSetsEqual(
            expectedModules,
            actualModules.toModulesForAssertion(),
        )
    }

    @Test
    fun `exporting two runtime modules`() {
        val project = buildProject(
            projectBuilder = {
                withName("shared")
            },
            configureProject = {
                configureRepositoriesForTests()
            }
        )

        project.setupForSwiftExport(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api("app.cash.sqldelight:runtime:2.1.0")
                    api("org.jetbrains.compose.runtime:runtime:1.8.2")
                }
            }
        )

        project.evaluate()

        val actualModules = project.realizeSwiftModules()

        val expectedModules = setOf(
            ExportedSwiftModuleForAssertion(
                moduleName = "AppCashSqldelightRuntime",
                artifactName = "runtime.klib",
                exportMode = SwiftExportedModuleMode.FULL
            ),
            ExportedSwiftModuleForAssertion(
                moduleName = "OrgJetbrainsComposeRuntimeRuntime",
                artifactName = "runtime-uikitSimArm64Main-1.8.2.klib",
                exportMode = SwiftExportedModuleMode.FULL
            ),
            ExportedSwiftModuleForAssertion(
                moduleName = "OrgJetbrainsKotlinxAtomicfu",
                artifactName = "atomicfu.klib",
                exportMode = SwiftExportedModuleMode.TRANSITIVE
            ),
            ExportedSwiftModuleForAssertion(
                moduleName = "OrgJetbrainsKotlinxKotlinxCoroutinesCore",
                artifactName = "kotlinx-coroutines-core.klib",
                exportMode = SwiftExportedModuleMode.TRANSITIVE
            ),
        )

        assertSetsEqual(
            expectedModules,
            actualModules.toModulesForAssertion(),
        )
    }

    @Test
    fun `excluded transitive dependencies not exported`() {
        val project = buildProject(
            projectBuilder = {
                withName("shared")
            },
            configureProject = {
                configureRepositoriesForTests()
            }
        )
        val projectDependency = project.subProject("subproject") {
            iosSimulatorArm64()
            sourceSets.commonMain.dependencies {
                implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.6.2") {
                    exclude(mapOf("group" to "org.jetbrains.kotlinx", "module" to "kotlinx-serialization-core"))
                }
            }
        }
        project.setupForSwiftExport(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api(projectDependency)
                    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0") {
                        exclude(mapOf("group" to "org.jetbrains.kotlinx", "module" to "atomicfu"))
                    }
                }
            }
        )

        project.evaluate()
        projectDependency.evaluate()

        val actualModules = project.realizeSwiftModules()

        val expectedModules = setOf(
            ExportedSwiftModuleForAssertion(
                moduleName = "OrgJetbrainsKotlinxKotlinxCoroutinesCore",
                artifactName = "kotlinx-coroutines-core.klib",
                exportMode = SwiftExportedModuleMode.TRANSITIVE
            ),
            ExportedSwiftModuleForAssertion(
                moduleName = "OrgJetbrainsKotlinxKotlinxDatetime",
                artifactName = "kotlinx-datetime.klib",
                exportMode = SwiftExportedModuleMode.TRANSITIVE
            ),
            ExportedSwiftModuleForAssertion(
                moduleName = "Subproject",
                artifactName = "subproject",
                exportMode = SwiftExportedModuleMode.FULL
            ),
        )

        assertSetsEqual(
            expectedModules,
            actualModules.toModulesForAssertion(),
        )
    }

    @Test
    fun `override renames a direct external api dependency`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            },
            swiftExport = {
                xcodeIntegration {
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0") {
                        moduleName.set("ByteString")
                    }
                }
            }
        )

        project.evaluate()

        val actualModules = project.realizeSwiftModules()

        assertSetsEqual(
            setOf(
                ExportedSwiftModuleForAssertion(
                    moduleName = "ByteString",
                    artifactName = "kotlinx-io-bytestring-iosSimulatorArm64Main-0.7.0.klib",
                    exportMode = SwiftExportedModuleMode.FULL,
                ),
            ),
            actualModules.toModulesForAssertion(),
        )
    }

    @Test
    fun `override sets the root package of a direct external api dependency`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            },
            swiftExport = {
                xcodeIntegration {
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0") {
                        rootPackage.set("kotlinx.io.bytestring")
                    }
                }
            }
        )

        project.evaluate()

        val actualModules = project.realizeSwiftModules()

        assertSetsEqual(
            setOf(
                ExportedSwiftModuleForAssertion(
                    moduleName = "OrgJetbrainsKotlinxKotlinxIoBytestring",
                    artifactName = "kotlinx-io-bytestring-iosSimulatorArm64Main-0.7.0.klib",
                    exportMode = SwiftExportedModuleMode.FULL,
                    flattenPackage = "kotlinx.io.bytestring",
                ),
            ),
            actualModules.toModulesForAssertion(),
        )
    }

    @Test
    fun `override applies regardless of the version it names`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            },
            swiftExport = {
                xcodeIntegration {
                    // Not the version in the graph: matching ignores it.
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.1.0") {
                        moduleName.set("ByteString")
                    }
                }
            }
        )

        project.evaluate()

        val actualModules = project.realizeSwiftModules()

        assertSetsEqual(
            setOf(
                ExportedSwiftModuleForAssertion(
                    moduleName = "ByteString",
                    artifactName = "kotlinx-io-bytestring-iosSimulatorArm64Main-0.7.0.klib",
                    exportMode = SwiftExportedModuleMode.FULL,
                ),
            ),
            actualModules.toModulesForAssertion(),
        )
    }

    @Test
    fun `override through a dependency provider renames the module`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            }
        )
        // Exercises the Provider branch, the one a version catalog accessor
        // (Provider<MinimalExternalModuleDependency>) takes.
        project.exportExtension.swift {
            xcodeIntegration {
                configure(project.provider { project.dependencies.create("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0") }) {
                    moduleName.set("ByteString")
                }
            }
        }

        project.evaluate()

        val actualModules = project.realizeSwiftModules()

        assertSetsEqual(
            setOf(
                ExportedSwiftModuleForAssertion(
                    moduleName = "ByteString",
                    artifactName = "kotlinx-io-bytestring-iosSimulatorArm64Main-0.7.0.klib",
                    exportMode = SwiftExportedModuleMode.FULL,
                ),
            ),
            actualModules.toModulesForAssertion(),
        )
    }

    @Test
    fun `override renames a direct project api dependency`() {
        val project = buildProject(
            projectBuilder = { withName("shared") },
            configureProject = { configureRepositoriesForTests() }
        )
        val projectDependency = project.subProject("subproject") {
            iosSimulatorArm64()
        }
        project.setupForSwiftExport(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api(projectDependency)
                }
            },
            swiftExport = {
                xcodeIntegration {
                    configure(projectDependency) {
                        moduleName.set("Renamed")
                        rootPackage.set("org.example.subproject")
                    }
                }
            }
        )

        project.evaluate()
        projectDependency.evaluate()

        val actualModules = project.realizeSwiftModules()

        assertSetsEqual(
            setOf(
                ExportedSwiftModuleForAssertion(
                    moduleName = "Renamed",
                    artifactName = "subproject",
                    exportMode = SwiftExportedModuleMode.FULL,
                    flattenPackage = "org.example.subproject",
                ),
            ),
            actualModules.toModulesForAssertion(),
        )
    }

    @Test
    fun `override renames a transitive dependency but its root package is ignored`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    implementation("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            },
            swiftExport = {
                xcodeIntegration {
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0") {
                        moduleName.set("ByteString")
                        rootPackage.set("kotlinx.io.bytestring")
                    }
                }
            }
        )

        project.evaluate()

        val actualModules = project.realizeSwiftModules()

        assertSetsEqual(
            setOf(
                ExportedSwiftModuleForAssertion(
                    moduleName = "ByteString",
                    artifactName = "kotlinx-io-bytestring-iosSimulatorArm64Main-0.7.0.klib",
                    exportMode = SwiftExportedModuleMode.TRANSITIVE,
                    flattenPackage = null,
                ),
            ),
            actualModules.toModulesForAssertion(),
        )
    }

    @Test
    fun `an override with an invalid module name fails`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            },
            swiftExport = {
                xcodeIntegration {
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0") {
                        moduleName.set("not-a-valid-swift-module")
                    }
                }
            }
        )

        project.evaluate()

        project.assertRealizingSwiftModulesFailsWith(
            KotlinToolingDiagnostics.SwiftExportInvalidModuleNameAtExecution(
                moduleName = "not-a-valid-swift-module",
                module = "org.jetbrains.kotlinx:kotlinx-io-bytestring-iossimulatorarm64:0.7.0",
            )
        )
    }

    @Test
    fun `an override with a reserved module name fails`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            },
            swiftExport = {
                xcodeIntegration {
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0") {
                        moduleName.set("KotlinRuntime")
                    }
                }
            }
        )

        project.evaluate()

        project.assertRealizingSwiftModulesFailsWith(
            KotlinToolingDiagnostics.SwiftExportReservedModuleNameAtExecution(
                reservedModuleName = "KotlinRuntime",
                module = "kotlinx-io-bytestring-iosSimulatorArm64Main-0.7.0.klib",
                integrationDsl = "xcodeIntegration",
            )
        )
    }

    @Test
    fun `a safe override can replace a reserved derived dependency name`() {
        val project = buildProject(
            projectBuilder = { withName("shared") },
            configureProject = { configureRepositoriesForTests() },
        )
        val projectDependency = project.subProject("KotlinRuntime") {
            iosSimulatorArm64()
        }
        project.setupForSwiftExport(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api(projectDependency)
                }
            },
            swiftExport = {
                xcodeIntegration {
                    configure(projectDependency) { moduleName.set("SafeRuntime") }
                }
            },
        )

        project.evaluate()
        projectDependency.evaluate()

        assertEquals("SafeRuntime", project.realizeSwiftModules().single().moduleName)
        project.assertNoDiagnostics(KotlinToolingDiagnostics.SwiftExportReservedModuleName)
        executionTimeDiagnostics.assertNoDiagnostics(KotlinToolingDiagnostics.SwiftExportReservedModuleNameAtExecution)
    }

    @Test
    fun `an override for a dependency absent from the graph is reported`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            },
            swiftExport = {
                xcodeIntegration {
                    configure("org.example:not-in-the-graph:1.0") { moduleName.set("Absent") }
                }
            }
        )

        project.evaluate()

        project.realizeSwiftModules()
        executionTimeDiagnostics.assertContainsDiagnostic(KotlinToolingDiagnostics.SwiftExportModuleResolutionError)
    }

    // KT-90135
    @Test
    fun `an unmatched override does not fail the task`() {
        val project = swiftExportProject(
            swiftExport = {
                xcodeIntegration {
                    configure("unknown:qa:1.0", SwiftExportVisibility.HIDDEN)
                }
            }
        )

        project.evaluate()

        // configure() only selects dependencies, so a selector that matches nothing changes no module.
        // Uses the task's own reporter, as a real build does, which would throw on a FATAL diagnostic.
        project.tasks.withType(SwiftExportTask::class.java).single().resolveSwiftExportedModules()
    }

    @Test
    fun `an override for a dependency that is never exported is reported`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                    // A JVM-only jar: it is in the graph but nothing is exported for it.
                    api("org.glassfish:jakarta.json:2.0.1")
                }
            },
            swiftExport = {
                xcodeIntegration {
                    configure("org.glassfish:jakarta.json:2.0.1") { moduleName.set("Json") }
                }
            }
        )

        project.evaluate()

        project.realizeSwiftModules()
        executionTimeDiagnostics.assertContainsDiagnostic(KotlinToolingDiagnostics.SwiftExportModuleResolutionError)
    }

    @Test
    fun `a matched override is not reported as unresolved`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    implementation("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            },
            swiftExport = {
                xcodeIntegration {
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0") { moduleName.set("ByteString") }
                }
            }
        )

        project.evaluate()

        val actualModules = project.realizeSwiftModules()

        assertEquals(listOf("ByteString"), actualModules.map { it.moduleName })
        executionTimeDiagnostics.assertNoDiagnostics(KotlinToolingDiagnostics.SwiftExportModuleResolutionError)
    }

    @Test
    fun `an override written against an available-at target variant is applied`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            },
            swiftExport = {
                xcodeIntegration {
                    // The klib is published under the target-suffixed module and the root module redirects to it,
                    // so the override must apply through either name.
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring-iossimulatorarm64:0.7.0") {
                        moduleName.set("ByteString")
                    }
                }
            }
        )

        project.evaluate()

        val actualModules = project.realizeSwiftModules()

        assertEquals(listOf("ByteString"), actualModules.map { it.moduleName })
        executionTimeDiagnostics.assertNoDiagnostics(KotlinToolingDiagnostics.SwiftExportModuleResolutionError)
    }

    @Test
    fun `two overrides producing the same module name fail`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
                }
            },
            swiftExport = {
                xcodeIntegration {
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0") { moduleName.set("Clash") }
                    configure("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0") { moduleName.set("Clash") }
                }
            }
        )

        project.evaluate()

        project.assertRealizingSwiftModulesFailsWith(KotlinToolingDiagnostics.SwiftExportDuplicateModuleNames)
    }

    @Test
    fun `an override clashing with the exported module name fails`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            },
            swiftExport = {
                moduleName.set("Shared")
                xcodeIntegration {
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0") { moduleName.set("Shared") }
                }
            }
        )

        project.evaluate()

        project.assertRealizingSwiftModulesFailsWith(
            KotlinToolingDiagnostics.SwiftExportDuplicateModuleNames(
                mapOf("Shared" to listOf("the module being exported", "org.jetbrains.kotlinx:kotlinx-io-bytestring-iossimulatorarm64:0.7.0")),
                "xcodeIntegration",
            )
        )
    }

    @Test
    fun `module names differing only in case are duplicates`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            },
            swiftExport = {
                moduleName.set("Shared")
                xcodeIntegration {
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0") { moduleName.set("shared") }
                }
            }
        )

        project.evaluate()

        project.assertRealizingSwiftModulesFailsWith(
            KotlinToolingDiagnostics.SwiftExportDuplicateModuleNames(
                mapOf("Shared/shared" to listOf("the module being exported", "org.jetbrains.kotlinx:kotlinx-io-bytestring-iossimulatorarm64:0.7.0")),
                "xcodeIntegration",
            )
        )
    }

    @Test
    fun `distinct module names are not reported as duplicates`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            },
            swiftExport = {
                moduleName.set("Shared")
                xcodeIntegration {
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0") { moduleName.set("ByteString") }
                }
            }
        )

        project.evaluate()

        val actualModules = project.realizeSwiftModules()

        assertEquals(listOf("ByteString"), actualModules.map { it.moduleName })
        executionTimeDiagnostics.assertNoDiagnostics(KotlinToolingDiagnostics.SwiftExportDuplicateModuleNames)
    }

    @Test
    fun `hidden visibility beats a direct api dependency`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            },
            swiftExport = {
                xcodeIntegration {
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0", SwiftExportVisibility.HIDDEN)
                }
            }
        )

        project.evaluate()

        assertSetsEqual(
            setOf(
                ExportedSwiftModuleForAssertion(
                    moduleName = "OrgJetbrainsKotlinxKotlinxIoBytestring",
                    artifactName = "kotlinx-io-bytestring-iosSimulatorArm64Main-0.7.0.klib",
                    exportMode = SwiftExportedModuleMode.HIDDEN,
                ),
            ),
            project.realizeSwiftModules().toModulesForAssertion(),
        )
    }

    @Test
    fun `hidden visibility applies to a transitive dependency`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    implementation("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            },
            swiftExport = {
                xcodeIntegration {
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0", SwiftExportVisibility.HIDDEN)
                }
            }
        )

        project.evaluate()

        assertSetsEqual(
            setOf(
                ExportedSwiftModuleForAssertion(
                    moduleName = "OrgJetbrainsKotlinxKotlinxIoBytestring",
                    artifactName = "kotlinx-io-bytestring-iosSimulatorArm64Main-0.7.0.klib",
                    exportMode = SwiftExportedModuleMode.HIDDEN,
                ),
            ),
            project.realizeSwiftModules().toModulesForAssertion(),
        )
    }

    @Test
    fun `exposed visibility promotes a transitive dependency and its root package now applies`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    implementation("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            },
            swiftExport = {
                xcodeIntegration {
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0") {
                        visibility.set(SwiftExportVisibility.EXPOSED)
                        rootPackage.set("kotlinx.io.bytestring")
                    }
                }
            }
        )

        project.evaluate()

        assertSetsEqual(
            setOf(
                ExportedSwiftModuleForAssertion(
                    moduleName = "OrgJetbrainsKotlinxKotlinxIoBytestring",
                    artifactName = "kotlinx-io-bytestring-iosSimulatorArm64Main-0.7.0.klib",
                    exportMode = SwiftExportedModuleMode.FULL,
                    flattenPackage = "kotlinx.io.bytestring",
                ),
            ),
            project.realizeSwiftModules().toModulesForAssertion(),
        )
    }

    @Test
    fun `visibility and module name can be declared in the same block`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    implementation("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            },
            swiftExport = {
                xcodeIntegration {
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0") {
                        visibility.set(SwiftExportVisibility.EXPOSED)
                        moduleName.set("ByteString")
                    }
                }
            }
        )

        project.evaluate()

        assertSetsEqual(
            setOf(
                ExportedSwiftModuleForAssertion(
                    moduleName = "ByteString",
                    artifactName = "kotlinx-io-bytestring-iosSimulatorArm64Main-0.7.0.klib",
                    exportMode = SwiftExportedModuleMode.FULL,
                ),
            ),
            project.realizeSwiftModules().toModulesForAssertion(),
        )
    }

    @Test
    fun `a hidden dependency keeps its root package unset`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            },
            swiftExport = {
                xcodeIntegration {
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0") {
                        visibility.set(SwiftExportVisibility.HIDDEN)
                        rootPackage.set("kotlinx.io.bytestring")
                    }
                }
            }
        )

        project.evaluate()

        assertSetsEqual(
            setOf(
                ExportedSwiftModuleForAssertion(
                    moduleName = "OrgJetbrainsKotlinxKotlinxIoBytestring",
                    artifactName = "kotlinx-io-bytestring-iosSimulatorArm64Main-0.7.0.klib",
                    exportMode = SwiftExportedModuleMode.HIDDEN,
                    flattenPackage = null,
                ),
            ),
            project.realizeSwiftModules().toModulesForAssertion(),
        )
    }

    @Test
    fun `a visibility override for a dependency absent from the graph is reported`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            },
            swiftExport = {
                xcodeIntegration {
                    configure("org.example:not-in-the-graph:1.0", SwiftExportVisibility.EXPOSED)
                }
            }
        )

        project.evaluate()

        project.realizeSwiftModules()
        executionTimeDiagnostics.assertContainsDiagnostic(KotlinToolingDiagnostics.SwiftExportModuleResolutionError)
    }

    @Test
    fun `a hidden module still participates in duplicate module name detection`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            },
            swiftExport = {
                moduleName.set("Shared")
                xcodeIntegration {
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0") {
                        visibility.set(SwiftExportVisibility.HIDDEN)
                        // Collides with the exported module itself.
                        moduleName.set("Shared")
                    }
                }
            }
        )

        project.evaluate()

        project.assertRealizingSwiftModulesFailsWith(KotlinToolingDiagnostics.SwiftExportDuplicateModuleNames)
    }

    @Test
    fun `promoting a transitive project dependency derives the same name as an api dependency would`() {
        val project = buildProject(
            projectBuilder = { withName("shared") },
            configureProject = { configureRepositoriesForTests() }
        )
        val projectDependency = project.subProject("subproject") {
            iosSimulatorArm64()
        }
        project.setupForSwiftExport(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    implementation(projectDependency)
                }
            },
            swiftExport = {
                xcodeIntegration {
                    configure(projectDependency, SwiftExportVisibility.EXPOSED)
                }
            }
        )

        project.evaluate()
        projectDependency.evaluate()

        assertSetsEqual(
            setOf(
                ExportedSwiftModuleForAssertion(
                    // Same name as with `api(projectDependency)`, not the coordinate-derived `SharedSubproject`.
                    moduleName = "Subproject",
                    artifactName = "subproject",
                    exportMode = SwiftExportedModuleMode.FULL,
                ),
            ),
            project.realizeSwiftModules().toModulesForAssertion(),
        )
    }

    @Test
    fun `an explicit module name still wins over the re-derived one`() {
        val project = buildProject(
            projectBuilder = { withName("shared") },
            configureProject = { configureRepositoriesForTests() }
        )
        val projectDependency = project.subProject("subproject") {
            iosSimulatorArm64()
        }
        project.setupForSwiftExport(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    implementation(projectDependency)
                }
            },
            swiftExport = {
                xcodeIntegration {
                    configure(projectDependency) {
                        visibility.set(SwiftExportVisibility.EXPOSED)
                        moduleName.set("Renamed")
                    }
                }
            }
        )

        project.evaluate()
        projectDependency.evaluate()

        assertSetsEqual(
            setOf(
                ExportedSwiftModuleForAssertion(
                    moduleName = "Renamed",
                    artifactName = "subproject",
                    exportMode = SwiftExportedModuleMode.FULL,
                ),
            ),
            project.realizeSwiftModules().toModulesForAssertion(),
        )
    }

    @Test
    fun `hiding a project dependency names its stub module the same regardless of the gradle scope`() {
        val project = buildProject(
            projectBuilder = { withName("shared") },
            configureProject = { configureRepositoriesForTests() }
        )
        val projectDependency = project.subProject("subproject") {
            iosSimulatorArm64()
        }
        project.setupForSwiftExport(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    implementation(projectDependency)
                }
            },
            swiftExport = {
                xcodeIntegration {
                    configure(projectDependency, SwiftExportVisibility.HIDDEN)
                }
            }
        )

        project.evaluate()
        projectDependency.evaluate()

        assertSetsEqual(
            setOf(
                ExportedSwiftModuleForAssertion(
                    // `Subproject` as with `api(...)`, not `SharedSubproject` as for a plain implementation dependency.
                    moduleName = "Subproject",
                    artifactName = "subproject",
                    exportMode = SwiftExportedModuleMode.HIDDEN,
                ),
            ),
            project.realizeSwiftModules().toModulesForAssertion(),
        )
    }

    @Test
    fun `promoting an external dependency keeps its derived name`() {
        val project = swiftExportProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    implementation("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            },
            swiftExport = {
                xcodeIntegration {
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0", SwiftExportVisibility.EXPOSED)
                }
            }
        )

        project.evaluate()

        assertSetsEqual(
            setOf(
                ExportedSwiftModuleForAssertion(
                    // External names come from the coordinates either way.
                    moduleName = "OrgJetbrainsKotlinxKotlinxIoBytestring",
                    artifactName = "kotlinx-io-bytestring-iosSimulatorArm64Main-0.7.0.klib",
                    exportMode = SwiftExportedModuleMode.FULL,
                ),
            ),
            project.realizeSwiftModules().toModulesForAssertion(),
        )
    }

    /** The export graph diagnostics reported while the Swift Export task runs. */
    private val executionTimeDiagnostics = mutableListOf<ExecutionTimeDiagnostic>()

    /** The export graph diagnostics are reported when the `swiftModules` provider is realized, not during configuration. */
    private fun Project.realizeSwiftModules(): List<SwiftExportedModule> =
        tasks.withType(SwiftExportTask::class.java).single()
            .resolveSwiftExportedModules(recordingExecutionTimeDiagnosticReporter(executionTimeDiagnostics))

    /**
     * A FATAL diagnostic is turned into an exception right away, and Gradle may wrap it in a `PropertyQueryException`,
     * hence the walk along the cause chain.
     */
    private fun Project.assertRealizingSwiftModulesFailsWith(diagnostic: ToolingDiagnosticFactory<*>) =
        assertRealizingSwiftModulesFails { executionTimeDiagnostics.assertContainsDiagnostic(diagnostic) }

    private fun Project.assertRealizingSwiftModulesFailsWith(diagnostic: ExecutionTimeDiagnostic) =
        assertRealizingSwiftModulesFails { executionTimeDiagnostics.assertContainsDiagnostic(diagnostic) }

    private fun Project.assertRealizingSwiftModulesFails(assertDiagnostic: () -> Unit) {
        val thrown = assertFails { realizeSwiftModules() }
        if (thrown.allCauses.none { it is InvalidUserCodeException }) {
            fail("Expected an InvalidUserCodeException in the cause chain, but got:\n${thrown.stackTraceToString()}")
        }
        assertDiagnostic()
    }
}

private fun swiftExportProject(
    configuration: String = "DEBUG",
    sdk: String = "iphonesimulator",
    archs: String = "arm64",
    projectBuilder: ProjectBuilder.() -> Unit = { },
    multiplatform: KotlinMultiplatformExtension.() -> Unit = {
        iosSimulatorArm64()
    },
    swiftExport: SwiftExportConfigurationDsl.() -> Unit = {},
): ProjectInternal = buildProjectWithMPP(
    projectBuilder = projectBuilder,
    preApplyCode = {
        applyEmbedAndSignEnvironment(
            configuration = configuration,
            sdk = sdk,
            archs = archs,
        )
        configureRepositoriesForTests()
    },
    code = {
        kotlin {
            multiplatform()
        }
        exportExtension.swift {
            xcodeIntegration()
            swiftExport()
        }
    }
)

private fun ProjectInternal.setupForSwiftExport(
    configuration: String = "DEBUG",
    sdk: String = "iphonesimulator",
    archs: String = "arm64",
    multiplatform: KotlinMultiplatformExtension.() -> Unit = {
        iosSimulatorArm64()
    },
    swiftExport: SwiftExportConfigurationDsl.() -> Unit = {},
) {
    applyEmbedAndSignEnvironment(
        configuration = configuration,
        sdk = sdk,
        archs = archs,
    )
    applyMultiplatformPlugin()
    kotlin {
        multiplatform()
    }
    exportExtension.swift {
        xcodeIntegration()
        swiftExport()
    }
}

private fun ProjectInternal.subProject(
    name: String,
    multiplatform: KotlinMultiplatformExtension.() -> Unit = { iosSimulatorArm64() },
): ProjectInternal = buildProjectWithMPP(
    projectBuilder = {
        withParent(this@subProject)
        withName(name)
    },
    code = {
        kotlin {
            multiplatform()
        }
    }
)

/**
 * Asserts that two sets are equal, but renders each set as a vertical, alphabetically sorted list of the string
 * representations of its elements. This makes the failure message much easier to eyeball and diff than the default
 * [Set.toString], because both sets are presented line-by-line in the same order.
 */
private fun <T> assertSetsEqual(expected: Set<T>, actual: Set<T>, message: String? = null) {
    fun Set<T>.renderAsSortedLines() = map { it.toString() }.sorted().joinToString(separator = "\n")
    assertEquals(expected.renderAsSortedLines(), actual.renderAsSortedLines(), message)
}

private fun List<SwiftExportedModule>.toModulesForAssertion() = mapToSetOrEmpty { module ->
    ExportedSwiftModuleForAssertion(
        moduleName = module.moduleName,
        artifactName = module.artifact.name,
        exportMode = module.exportMode,
        flattenPackage = module.rootPackage,
    )
}

private data class ExportedSwiftModuleForAssertion(
    val moduleName: String,
    val artifactName: String,
    val exportMode: SwiftExportedModuleMode,
    val flattenPackage: String? = null,
)

class ExportExtensionSwiftPackageIntegrationTests {

    @BeforeTest
    fun runOnMacOSOnly() {
        Assumptions.assumeTrue(KotlinNativeHost.current().isSupportedMacOs, "macOS host required for this test")
    }

    private fun Project.assertSwiftPackageTasksRegistered(registered: Boolean) {
        listOf(
            "exportDebugSwiftPackage", "exportReleaseSwiftPackage",
            "generateDebugSwiftPackage", "generateReleaseSwiftPackage",
            "assembleDebugSwiftPackageBinary", "assembleReleaseSwiftPackageBinary",
        ).forEach { name ->
            assertEquals(registered, tasks.findByName(name) != null, "Expected task $name registered=$registered")
        }
    }

    @Test
    fun `test package tasks are registered when the swift package integration is activated`() {
        val project = exportDslProject {
            exportExtension.swift {
                moduleName.set("Shared")
                swiftPackageIntegration {
                    outputDirectory.set(layout.projectDirectory.dir("iosApp/SharedPackage"))
                }
            }
        }

        project.assertSwiftPackageTasksRegistered(true)
        assertNull(project.tasks.findByName(EMBED_SWIFT_EXPORT_TASK_NAME))
    }

    @Test
    fun `test the swift package integration exports next to the build script by default`() {
        val project = exportDslProject {
            exportExtension.swift {
                moduleName.set("Shared")
                swiftPackageIntegration()
            }
        }

        project.assertSwiftPackageTasksRegistered(true)
        val exportTask = assertIs<Sync>(project.tasks.findByName("exportDebugSwiftPackage"))
        assertEquals(project.projectDir.resolve("SwiftPackage/Debug"), exportTask.destinationDir)
    }

    @Test
    fun `test the swift package product is named after the module by default`() {
        val project = exportDslProject {
            exportExtension.swift {
                moduleName.set("Shared")
                swiftPackageIntegration()
            }
        }

        val generateTask = assertIs<GenerateSPMPackageFromSwiftExport>(project.tasks.findByName("generateDebugSwiftPackage"))
        assertEquals("SharedLibrary", generateTask.swiftLibraryName.get())
    }

    @Test
    fun `test the swift package product name is configurable`() {
        val project = exportDslProject {
            exportExtension.swift {
                moduleName.set("Shared")
                swiftPackageIntegration {
                    productName.set("SharedKit")
                }
            }
        }

        listOf("generateDebugSwiftPackage", "generateReleaseSwiftPackage").forEach { name ->
            val generateTask = assertIs<GenerateSPMPackageFromSwiftExport>(project.tasks.findByName(name))
            assertEquals("SharedKit", generateTask.swiftLibraryName.get(), name)
        }
    }

    @Test
    fun `test the default swift package product name can be read while the dsl is configured`() {
        var defaultWithModuleName: String? = null
        exportDslProject {
            exportExtension.swift {
                moduleName.set("Shared")
                swiftPackageIntegration {
                    defaultWithModuleName = productName.get()
                }
            }
        }
        assertEquals("SharedLibrary", defaultWithModuleName)
    }

    @Test
    fun `test the default swift package product name follows the project name without a module name`() {
        val project = buildProjectWithMPP(projectBuilder = { withName("my-shared") })
        var default: String? = null
        project.exportExtension.swift {
            swiftPackageIntegration {
                default = productName.get()
            }
        }
        assertEquals("MySharedLibrary", default)
    }

    @Test
    fun `test a blank swift package product name is reported`() {
        listOf("", "  ").forEach { blankName ->
            val project = exportDslProject {
                exportExtension.swift {
                    moduleName.set("Shared")
                    swiftPackageIntegration {
                        productName.set(blankName)
                    }
                }
            }

            project.assertContainsDiagnostic(KotlinToolingDiagnostics.SwiftPackageBlankProductName(project.path))
        }
    }

    @Test
    fun `test a swift package product name that is not an identifier is not reported`() {
        val project = exportDslProject {
            exportExtension.swift {
                moduleName.set("Shared")
                swiftPackageIntegration {
                    productName.set("Shared-Kit")
                }
            }
        }

        project.assertNoDiagnostics(KotlinToolingDiagnostics.SwiftPackageBlankProductName)
    }

    @Test
    fun `test swift export configured without apple targets is reported and registers no task`() {
        val project = exportDslProject(multiplatform = { jvm() }) {
            exportExtension.swift {
                moduleName.set("Shared")
                swiftPackageIntegration { }
            }
        }

        project.assertContainsDiagnostic(KotlinToolingDiagnostics.SwiftExportWithoutAppleTargets)
        project.assertSwiftPackageTasksRegistered(false)
    }

    @Test
    fun `test package tasks are not registered without the swift package integration`() {
        val project = exportDslProject {
            exportExtension.swift {
                moduleName.set("Shared")
                xcodeIntegration()
            }
        }

        project.assertSwiftPackageTasksRegistered(false)
    }

    @Test
    fun `test both integrations register both task sets`() {
        val project = exportDslProject {
            exportExtension.swift {
                moduleName.set("Shared")
                xcodeIntegration()
                swiftPackageIntegration {
                    outputDirectory.set(layout.projectDirectory.dir("iosApp/SharedPackage"))
                }
            }
        }

        project.assertSwiftPackageTasksRegistered(true)
        assertNotNull(project.tasks.findByName(EMBED_SWIFT_EXPORT_TASK_NAME))
    }

    @Test
    fun `test package tasks are not registered without apple targets`() {
        val project = exportDslProject(multiplatform = { jvm() }) {
            exportExtension.swift {
                moduleName.set("Shared")
                swiftPackageIntegration {
                    outputDirectory.set(layout.projectDirectory.dir("iosApp/SharedPackage"))
                }
            }
        }

        project.assertSwiftPackageTasksRegistered(false)
    }

    @Test
    fun `test the swift package integration can be activated before the module is configured`() {
        val project = exportDslProject {
            exportExtension.swift {
                swiftPackageIntegration {
                    outputDirectory.set(layout.projectDirectory.dir("iosApp/SharedPackage"))
                }
            }
            exportExtension.swift {
                moduleName.set("Shared")
            }
        }

        project.assertSwiftPackageTasksRegistered(true)
    }

    @Test
    fun `test export task depends on the per target swift export and link tasks`() {
        val project = exportDslProject(multiplatform = { iosArm64(); iosSimulatorArm64() }) {
            exportExtension.swift {
                moduleName.set("Shared")
                swiftPackageIntegration {
                    outputDirectory.set(layout.projectDirectory.dir("iosApp/SharedPackage"))
                }
            }
        }

        val exportTask = assertNotNull(project.tasks.findByName("exportDebugSwiftPackage"))
        val dependencyNames = exportTask.taskDependencies.getDependencies(exportTask).map { it.name }.toSet()
        assertEquals(setOf("generateDebugSwiftPackage", "assembleDebugSwiftPackageBinary"), dependencyNames)

        val assembleTask = assertNotNull(project.tasks.findByName("assembleDebugSwiftPackageBinary"))
        val assembleDependencies = assembleTask.taskDependencies.getDependencies(assembleTask).map { it.name }.toSet()
        assertEquals(
            setOf("linkSwiftPackageBinaryDebugStaticIosArm64", "linkSwiftPackageBinaryDebugStaticIosSimulatorArm64"),
            assembleDependencies,
        )

        val generateTask = assertNotNull(project.tasks.findByName("generateDebugSwiftPackage"))
        val generateDependencies = generateTask.taskDependencies.getDependencies(generateTask).map { it.name }.toSet()
        assertEquals(setOf("iosArm64SwiftPackageExport", "iosSimulatorArm64SwiftPackageExport"), generateDependencies)
    }

    @Test
    fun `KT-74564 - link task depends on the swift package compilation when binaries read freeCompilerArgs`() {
        val project = exportDslProject(
            multiplatform = {
                iosArm64 {
                    // += reads freeCompilerArgs, which instantiates the link task
                    binaries.configureEach { it.freeCompilerArgs += "-Xfoo" }
                }
            }
        ) {
            exportExtension.swift {
                moduleName.set("Shared")
                swiftPackageIntegration { }
            }
        }

        val linkTask = project.tasks.getByName("linkSwiftPackageBinaryDebugStaticIosArm64")
        linkTask.assertDependsOn(project.tasks.getByName("compileSwiftPackageMainKotlinIosArm64"))
    }

    @Test
    fun `test the generate task combines the swift export output of every apple target`() {
        val project = exportDslProject(multiplatform = { iosArm64(); iosSimulatorArm64(); macosArm64() }) {
            exportExtension.swift {
                moduleName.set("Shared")
                swiftPackageIntegration {
                    outputDirectory.set(layout.projectDirectory.dir("iosApp/SharedPackage"))
                }
            }
        }

        val generateTask = assertIs<GenerateSPMPackageFromSwiftExport>(project.tasks.findByName("generateDebugSwiftPackage"))
        val targetOutputs = generateTask.targetOutputs.get()

        assertEquals(
            listOf(KonanTarget.IOS_ARM64, KonanTarget.IOS_SIMULATOR_ARM64, KonanTarget.MACOS_ARM64),
            targetOutputs.map { it.target.get() },
        )
        assertNull(generateTask.swiftExportOutputDirectory.orNull)
        // The headers are only collected for the Xcode integration.
        assertFalse(generateTask.collectIncludes.get())
        val swiftExportDirectory = project.layout.buildDirectory.dir("SwiftPackageExport").get().asFile
        assertEquals(
            listOf("iosArm64", "iosSimulatorArm64", "macosArm64").map { swiftExportDirectory.resolve("$it/output/modules.json") },
            targetOutputs.map { it.swiftModulesFile.get().asFile },
        )
    }

    @Test
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    fun `test the swift pm import cinterop is reexported by the package run`() {
        val project = swiftPMImportPackageProject()

        // So the API can expose the imported types, as it can in the Xcode flow.
        val runTask = assertIs<SwiftExportTask>(project.tasks.findByName("iosArm64SwiftPackageExport"))
        assertEquals("${project.name}-cinterop-swiftPMImport", runTask.cinteropModuleName.get())
    }

    @Test
    fun `test the imported swift packages reach the generate task`() {
        val project = swiftPMImportPackageProject()

        // Declared in the exported manifest, so the consumer links what the Kotlin binary refers to.
        val generateTask = assertIs<GenerateSPMPackageFromSwiftExport>(project.tasks.findByName("generateDebugSwiftPackage"))
        assertEquals(setOf("localSwiftPackage", "Lib"), generateTask.swiftPMDependencies.get().map { it.packageName }.toSet())
        assertEquals(project.projectDir.resolve("iosApp/SharedPackage/Debug").absolutePath, generateTask.exportDirectoryPath.get())
    }

    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    private fun swiftPMImportPackageProject() = exportDslProject(multiplatform = { iosArm64(); iosSimulatorArm64() }) {
        multiplatformExtension.extensions.getByType(SwiftPMImportExtension::class.java).apply {
            localSwiftPackage(layout.projectDirectory.dir("../localSwiftPackage"), products = listOf("LocalSwiftPackage"))
            swiftPackage("https://github.com/example/Lib.git", version = "1.2.0", products = listOf("Lib"))
        }
        exportExtension.swift {
            moduleName.set("Shared")
            swiftPackageIntegration {
                outputDirectory.set(layout.projectDirectory.dir("iosApp/SharedPackage"))
            }
        }
    }

    @Test
    fun `test the generate task reads the output of targets declared with custom names`() {
        val project = exportDslProject(multiplatform = { iosArm64("phone"); macosArm64("desktop") }) {
            exportExtension.swift {
                moduleName.set("Shared")
                swiftPackageIntegration {
                    outputDirectory.set(layout.projectDirectory.dir("iosApp/SharedPackage"))
                }
            }
        }

        val generateTask = assertIs<GenerateSPMPackageFromSwiftExport>(project.tasks.findByName("generateDebugSwiftPackage"))
        val swiftExportDirectory = project.layout.buildDirectory.dir("SwiftPackageExport").get().asFile
        assertEquals(
            listOf(
                KonanTarget.MACOS_ARM64 to swiftExportDirectory.resolve("desktop/output/modules.json"),
                KonanTarget.IOS_ARM64 to swiftExportDirectory.resolve("phone/output/modules.json"),
            ),
            generateTask.targetOutputs.get().map { it.target.get() to it.swiftModulesFile.get().asFile },
        )
    }

    @Test
    fun `test the assemble task declares one xcframework slice per apple platform group`() {
        val project = exportDslProject(multiplatform = { iosArm64(); iosSimulatorArm64() }) {
            exportExtension.swift {
                moduleName.set("Shared")
                swiftPackageIntegration {
                    outputDirectory.set(layout.projectDirectory.dir("iosApp/SharedPackage"))
                }
            }
        }

        val assembleTask = assertIs<AssembleSwiftPackageBinary>(project.tasks.findByName("assembleDebugSwiftPackageBinary"))
        assertEquals(listOf("ios", "iosSimulator"), assembleTask.sliceNames)
    }

    @Test
    fun `test an export only runs the swift export runs and links of its own build type`() {
        val project = exportDslProject(multiplatform = { iosArm64(); iosSimulatorArm64() }) {
            exportExtension.swift {
                moduleName.set("Shared")
                swiftPackageIntegration {
                    outputDirectory.set(layout.projectDirectory.dir("iosApp/SharedPackage"))
                }
            }
        }

        fun dependencyClosure(taskName: String): Set<String> {
            val visited = mutableSetOf<Task>()
            fun visit(task: Task) {
                if (visited.add(task)) task.taskDependencies.getDependencies(task).forEach(::visit)
            }
            visit(project.tasks.getByName(taskName))
            return visited.map { it.name }.toSet()
        }

        val debugClosure = dependencyClosure("exportDebugSwiftPackage")
        assertEquals(
            setOf("iosArm64SwiftPackageExport", "iosSimulatorArm64SwiftPackageExport"),
            debugClosure.filter { it.endsWith("SwiftPackageExport") }.toSet(),
        )
        assertEquals(emptySet(), debugClosure.filter { "Release" in it }.toSet())
        assertEquals(emptySet(), debugClosure.filter { "SwiftExportBinary" in it || it.endsWith("SwiftExport") }.toSet())
    }

    @Test
    fun `test the settings and overrides of the package integration reach its own swift export run`() {
        val project = exportDslProject(
            withXcodeEnvironment = true,
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            }
        ) {
            exportExtension.swift {
                moduleName.set("Shared")
                xcodeIntegration {
                    settings.put("SETTING", "xcode")
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0") { moduleName.set("ForXcode") }
                }
                swiftPackageIntegration {
                    outputDirectory.set(layout.projectDirectory.dir("iosApp/SharedPackage"))
                    settings.put("SETTING", "package")
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0") { moduleName.set("ForPackage") }
                }
            }
        }

        val xcodeRun = assertIs<SwiftExportTask>(project.tasks.findByName("iosSimulatorArm64SwiftExport"))
        val packageRun = assertIs<SwiftExportTask>(project.tasks.findByName("iosSimulatorArm64SwiftPackageExport"))

        assertEquals(mapOf("SETTING" to "xcode"), xcodeRun.parameters.swiftExportSettings.get())
        assertEquals(mapOf("SETTING" to "package"), packageRun.parameters.swiftExportSettings.get())
        assertEquals(listOf<String?>("ForXcode"), xcodeRun.dependencyOptionsOverrides.get().values.map { it.moduleName })
        assertEquals(listOf<String?>("ForPackage"), packageRun.dependencyOptionsOverrides.get().values.map { it.moduleName })
    }

    @Test
    fun `test every build type is exported into its own subdirectory of the output directory`() {
        val project = exportDslProject {
            exportExtension.swift {
                moduleName.set("Shared")
                swiftPackageIntegration {
                    outputDirectory.set(layout.projectDirectory.dir("iosApp/SharedPackage"))
                }
            }
        }

        val debugTask = assertIs<Sync>(project.tasks.findByName("exportDebugSwiftPackage"))
        val releaseTask = assertIs<Sync>(project.tasks.findByName("exportReleaseSwiftPackage"))

        assertEquals(
            project.layout.projectDirectory.dir("iosApp/SharedPackage/Debug").asFile,
            debugTask.destinationDir,
        )
        assertEquals(
            project.layout.projectDirectory.dir("iosApp/SharedPackage/Release").asFile,
            releaseTask.destinationDir,
        )
    }

    @Test
    fun `test the export task keeps the state of xcode and swiftpm in the package directory`() {
        val project = exportDslProject {
            exportExtension.swift {
                moduleName.set("Shared")
                swiftPackageIntegration {
                    outputDirectory.set(layout.projectDirectory.dir("iosApp/SharedPackage"))
                }
            }
        }

        val exportTask = assertIs<Sync>(project.tasks.findByName("exportDebugSwiftPackage"))
        assertEquals(setOf(".swiftpm/**", ".build/**"), exportTask.preserve.includes)
    }

    @Test
    fun `test the package platforms are sorted and have no duplicates`() {
        assertEquals(
            listOf(SwiftPackagePlatform("iOS", "18.0"), SwiftPackagePlatform("macOS", "15.0")),
            swiftPackagePlatforms(listOf(Family.OSX, Family.IOS, Family.IOS)),
        )
    }

    @Test
    fun `test the generate task declares the platforms of the exported targets`() {
        val project = exportDslProject {
            exportExtension.swift {
                moduleName.set("Shared")
                swiftPackageIntegration {
                    outputDirectory.set(layout.projectDirectory.dir("iosApp/SharedPackage"))
                }
            }
        }

        val generateTask = assertIs<GenerateSPMPackageFromSwiftExport>(project.tasks.findByName("generateDebugSwiftPackage"))
        assertEquals(listOf(SwiftPackagePlatform("iOS", "18.0")), generateTask.platforms.get())
    }

    // KT-91059
    @Test
    fun `an unresolved override of the swift package integration points at that integration`() {
        val project = exportDslProject {
            exportExtension.swift {
                moduleName.set("Shared")
                swiftPackageIntegration {
                    configure("org.example:not-in-the-graph:1.0") { moduleName.set("Absent") }
                }
            }
        }

        project.resolveSwiftPackageExportModules()

        executionTimeDiagnostics.assertContainsDiagnostic(
            KotlinToolingDiagnostics.SwiftExportModuleResolutionError(
                listOf("org.example:not-in-the-graph"),
                "export { swift { swiftPackageIntegration { configure() } } }",
            )
        )
    }

    // KT-91059
    @Test
    fun `a module name clash in the swift package integration points at that integration`() {
        val project = exportDslProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            }
        ) {
            exportExtension.swift {
                moduleName.set("Shared")
                swiftPackageIntegration {
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0") { moduleName.set("Shared") }
                }
            }
        }

        // The diagnostic is FATAL, so the reporter throws right after recording it.
        assertFails { project.resolveSwiftPackageExportModules() }

        executionTimeDiagnostics.assertContainsDiagnostic(
            KotlinToolingDiagnostics.SwiftExportDuplicateModuleNames(
                mapOf("Shared" to listOf("the module being exported", "org.jetbrains.kotlinx:kotlinx-io-bytestring-iossimulatorarm64:0.7.0")),
                "swiftPackageIntegration",
            )
        )
    }

    // KT-91396
    @Test
    fun `an override with a reserved module name of the swift package integration points at that integration`() {
        val project = exportDslProject(
            multiplatform = {
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0")
                }
            }
        ) {
            exportExtension.swift {
                swiftPackageIntegration {
                    configure("org.jetbrains.kotlinx:kotlinx-io-bytestring:0.7.0") { moduleName.set("KotlinRuntime") }
                }
            }
        }

        // The diagnostic is FATAL, so the reporter throws right after recording it.
        assertFails { project.resolveSwiftPackageExportModules() }

        executionTimeDiagnostics.assertContainsDiagnostic(
            KotlinToolingDiagnostics.SwiftExportReservedModuleNameAtExecution(
                reservedModuleName = "KotlinRuntime",
                module = "kotlinx-io-bytestring-iosSimulatorArm64Main-0.7.0.klib",
                integrationDsl = "swiftPackageIntegration",
            )
        )
    }

    /** The export graph diagnostics reported while the Swift Export task runs. */
    private val executionTimeDiagnostics = mutableListOf<ExecutionTimeDiagnostic>()

    private fun Project.resolveSwiftPackageExportModules() =
        swiftPackageExportRun().resolveSwiftExportedModules(recordingExecutionTimeDiagnosticReporter(executionTimeDiagnostics))

    private fun Project.swiftPackageExportRun(): SwiftExportTask =
        assertIs<SwiftExportTask>(tasks.findByName("iosSimulatorArm64SwiftPackageExport"))
}
