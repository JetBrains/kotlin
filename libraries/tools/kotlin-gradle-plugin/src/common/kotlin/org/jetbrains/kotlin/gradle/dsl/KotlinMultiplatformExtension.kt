/*
 * Copyright 2010-2018 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.dsl

import org.gradle.api.Action
import org.gradle.api.InvalidUserCodeException
import org.gradle.api.NamedDomainObjectCollection
import org.gradle.api.Project
import org.gradle.api.model.ObjectFactory
import org.gradle.api.plugins.ExtensionContainer
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.InternalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.internal.dsl.KotlinMultiplatformSourceSetConventionsImpl
import org.jetbrains.kotlin.gradle.internal.syncCommonMultiplatformOptions
import org.jetbrains.kotlin.gradle.plugin.*
import org.jetbrains.kotlin.gradle.plugin.KotlinPluginLifecycle.Stage.AfterFinaliseDsl
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.Companion.kotlinPropertiesProvider
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.diagnostics.reportDiagnosticOncePerBuild
import org.jetbrains.kotlin.gradle.plugin.hierarchy.KotlinHierarchyDslImpl
import org.jetbrains.kotlin.gradle.plugin.hierarchy.redundantDependsOnEdgesTracker
import org.jetbrains.kotlin.gradle.plugin.mpp.*
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.SwiftExportExtension
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftimport.swiftPMImportIdeModelProvider
import org.jetbrains.kotlin.gradle.targets.android.internal.InternalKotlinTargetPreset
import org.jetbrains.kotlin.gradle.targets.js.dsl.KotlinJsTargetDsl
import org.jetbrains.kotlin.gradle.targets.js.dsl.KotlinWasmJsTargetDsl
import org.jetbrains.kotlin.gradle.targets.js.dsl.KotlinWasmWasiTargetDsl
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinWasmTargetPreset
import org.jetbrains.kotlin.gradle.utils.KotlinCommonCompilerOptionsDefault
import org.jetbrains.kotlin.gradle.utils.addConfigurationMetrics
import org.jetbrains.kotlin.gradle.utils.newInstance
import org.jetbrains.kotlin.konan.target.NativeCustomSdk
import org.jetbrains.kotlin.statistics.metrics.BooleanMetrics
import java.io.File
import javax.inject.Inject

internal fun ExtensionContainer.KotlinMultiplatformExtension(
    objectFactory: ObjectFactory,
    project: Project,
): KotlinMultiplatformExtension {
    val targetsContainer = objectFactory.newInstance<DefaultKotlinTargetsContainer>()
    val presetsContainer = objectFactory.DefaultKotlinTargetContainerWithPresetFunctions(targetsContainer.targets, project)
    return create(
        KOTLIN_PROJECT_EXTENSION_NAME,
        KotlinMultiplatformExtension::class.java,
        targetsContainer,
        presetsContainer,
    )
}

@KotlinGradlePluginPublicDsl
abstract class KotlinMultiplatformExtension
@Inject
internal constructor(
    project: Project,
    private val targetsContainer: KotlinTargetsContainer,
    internal val presetFunctions: DefaultKotlinTargetContainerWithPresetFunctions = project.objects
        .DefaultKotlinTargetContainerWithPresetFunctions(targetsContainer.targets, project),
) : KotlinTargetsContainer by targetsContainer,
    KotlinProjectExtension(project),
    KotlinTargetContainerWithPresetFunctions by presetFunctions,
    KotlinTargetContainerWithJsPresetFunctions,
    KotlinTargetContainerWithWasmPresetFunctions,
    KotlinHierarchyDsl,
    KotlinPublishingDsl,
    HasConfigurableKotlinCompilerOptions<KotlinCommonCompilerOptions>,
    KotlinMultiplatformSourceSetConventions by KotlinMultiplatformSourceSetConventionsImpl {

    @InternalKotlinGradlePluginApi
    constructor(
        project: Project,
    ) : this(
        project = project,
        targetsContainer = project.objects.newInstance<KotlinTargetsContainer>(),
    )

    final override val targets: NamedDomainObjectCollection<KotlinTarget>
        get() = targetsContainer.targets

    /**
     * Creates a Kotlin/Native target using an external [sdk]. Omit [sdk] to publish a portable
     * Kotlin library from `customSdkMain` without resolving any platform libraries.
     * With multiple SDK targets, give each a distinct [name]. The default hierarchy creates
     * `customSdkMain` and `customSdkTest` for their shared sources.
     */
    @ExperimentalKotlinGradlePluginApi
    fun customSdk(
        sdk: File? = null,
        name: String = "customSdk",
        configure: KotlinNativeTarget.() -> Unit = {},
    ): KotlinNativeTarget {
        val existing = (targets.findByName(name) as? KotlinNativeTarget)?.customSdkPreset
        val directory = sdk?.absoluteFile?.normalize()
        require(existing == null || existing.sdk?.root == directory) { "Target '$name' already uses a different SDK." }
        require(targets.none {
            it is KotlinNativeTarget && it.customSdkPreset != null && it.name != name &&
                    (name == "customSdk" || it.name == "customSdk")
        }) {
            "Specify a name for each custom SDK target. 'customSdk' is reserved for shared source sets when using multiple SDKs."
        }
        val preset = existing ?: CustomSdkTargetPreset(project, directory?.let { NativeCustomSdk.read(it.path) })
        return presetFunctions.configureOrCreate(name, preset, project, configure)
    }

    @Suppress("DEPRECATION")
    @Deprecated(
        "Kotlin/JS IR is the only supported compiler type. Use js(name, configure) instead. Scheduled for removal in Kotlin 2.6.",
        replaceWith = ReplaceWith("js(name, configure)"),
        level = DeprecationLevel.WARNING,
    )
    override fun js(
        name: String,
        compiler: KotlinJsCompilerType,
        configure: KotlinJsTargetDsl.() -> Unit,
    ): KotlinJsTargetDsl {
        @Suppress("UNCHECKED_CAST")
        return presetFunctions.configureOrCreate(
            name,
            presetFunctions.presets.getByName(
                "js"
            ) as InternalKotlinTargetPreset<KotlinJsTargetDsl>,
            project,
            configure
        )
    }

    override fun wasmJs(
        name: String,
        configure: KotlinWasmJsTargetDsl.() -> Unit,
    ): KotlinWasmJsTargetDsl =
        presetFunctions.configureOrCreate(
            name,
            presetFunctions.presets.getByName("wasmJs") as KotlinWasmTargetPreset,
            project,
            configure
        )

    @ExperimentalWasmDsl
    override fun wasmWasi(
        name: String,
        configure: KotlinWasmWasiTargetDsl.() -> Unit,
    ): KotlinWasmWasiTargetDsl =
        presetFunctions.configureOrCreate(
            name,
            presetFunctions.presets.getByName("wasmWasi") as KotlinWasmTargetPreset,
            project,
            configure
        )

    fun dependencies(configure: Action<KotlinDependencies>) = dependencies { configure.execute(this) }

    fun dependencies(configure: KotlinDependencies.() -> Unit) {
        project.addConfigurationMetrics {
            it.put(BooleanMetrics.KMP_TOP_LEVEL_DEPENDENCIES_BLOCK, true)
        }
        dependencies.configure()
    }

    internal suspend fun awaitTargets(): NamedDomainObjectCollection<KotlinTarget> {
        AfterFinaliseDsl.await()
        return targets
    }

    private val presetExtension = project.objects.DefaultTargetsFromPresetExtension(
        targets,
        project,
    )

    @Suppress("DEPRECATION")
    @Deprecated(
        message = targetsExtensionDeprecationMessage,
        level = DeprecationLevel.WARNING,
    )
    fun targets(configure: Action<TargetsFromPresetExtension>) {
        configure.execute(presetExtension)
    }

    @Suppress("DEPRECATION")
    @Deprecated(
        message = targetsExtensionDeprecationMessage,
        level = DeprecationLevel.WARNING,
    )
    fun targets(configure: TargetsFromPresetExtension.() -> Unit) {
        configure(presetExtension)
    }

    internal val hierarchy by lazy { KotlinHierarchyDslImpl(targets, sourceSets, redundantDependsOnEdgesTracker) }

    /**
     * Sets up a 'natural'/'default' hierarchy withing [KotlinTarget]'s in the project.
     *
     * #### Example
     *
     * ```kotlin
     * kotlin {
     *     applyDefaultHierarchyTemplate() // <- position of this call is not relevant!
     *
     *     iosX64()
     *     iosArm64()
     *     linuxX64()
     *     linuxArm64()
     * }
     * ```
     *
     * Will create the following shared [SourceSet][KotlinSourceSet]s:
     *
     * - `iosMain`, `iosTest`
     * - `appleMain`, `appleTest`
     * - `linuxMain`, `linuxTest`
     * - `nativeMain`, `nativeTest`
     *
     * Hierarchy:
     * ```text
     *                                    common
     *                                      │
     *                         ┌────────────┴──────────────┐
     *                         │                           │
     *                       native                       ...
     *                         │
     *             ┌───────┬───┴───┬───────────┐
     *             │       │       │           │
     *           apple   linux   mingw   androidNative
     *             │
     *   ┌──────┬──┴──┬────────┐
     *   │      │     │        │
     * macos   ios   tvos   watchos
     * ```
     *
     * @see KotlinHierarchyTemplate.extend
     */
    fun applyDefaultHierarchyTemplate() = applyHierarchyTemplate(KotlinHierarchyTemplate.default)

    /**
     * @see applyDefaultHierarchyTemplate
     * @see applyHierarchyTemplate
     * @param extension: Additionally extend the default hierarchy with additional groups
     *
     */
    @ExperimentalKotlinGradlePluginApi
    fun applyDefaultHierarchyTemplate(extension: KotlinHierarchyBuilder.Root.() -> Unit) {
        hierarchy.applyHierarchyTemplate(KotlinHierarchyTemplate.default, extension)
    }

    @ExperimentalKotlinGradlePluginApi
    override fun applyHierarchyTemplate(template: KotlinHierarchyTemplate) {
        hierarchy.applyHierarchyTemplate(template)
    }

    @ExperimentalKotlinGradlePluginApi
    override fun applyHierarchyTemplate(template: KotlinHierarchyTemplate, extension: KotlinHierarchyBuilder.Root.() -> Unit) {
        hierarchy.applyHierarchyTemplate(template, extension)
    }

    @ExperimentalKotlinGradlePluginApi
    override fun applyHierarchyTemplate(template: KotlinHierarchyBuilder.Root.() -> Unit) {
        hierarchy.applyHierarchyTemplate(template)
    }

    @Suppress("unused") // DSL
    val testableTargets: NamedDomainObjectCollection<KotlinTargetWithTests<*, *>>
        get() = targets.withType(KotlinTargetWithTests::class.java)

    fun metadata(configure: KotlinOnlyTarget<KotlinMetadataCompilation<Any>>.() -> Unit = { }): KotlinOnlyTarget<KotlinMetadataCompilation<Any>> =
        @Suppress("UNCHECKED_CAST")
        (targets.getByName(KotlinMetadataTarget.METADATA_TARGET_NAME) as KotlinOnlyTarget<KotlinMetadataCompilation<Any>>).also(configure)

    fun metadata(configure: Action<KotlinOnlyTarget<KotlinMetadataCompilation<Any>>>) = metadata { configure.execute(this) }

    fun withSourcesJar(publish: Boolean = true) {
        targets.all { it.withSourcesJar(publish) }
    }

    internal val rootSoftwareComponent: KotlinSoftwareComponent by lazy {
        KotlinSoftwareComponentWithCoordinatesAndPublication(
            project,
            "kotlin",
            targets,
        )
    }

    override val publishing: KotlinPublishing = project.objects.newInstance<KotlinMultiplatformPublishing>()

    override val compilerOptions: KotlinCommonCompilerOptions =
        project.objects.KotlinCommonCompilerOptionsDefault(project)
            .also {
                syncCommonMultiplatformOptions(it)
            }

    // This getter is consumed during KMP import in KotlinMPPGradleModelBuilder
    internal val swiftPMImportIdeModel
        get() = if (!project.kotlinPropertiesProvider.disableSwiftPMImport) project.swiftPMImportIdeModelProvider().get() else null

    /**
     * The Swift Export extension of this project.
     *
     * Unlike [swiftExport], reading this property doesn't request Swift Export for this project.
     */
    internal val swiftExportInternal: SwiftExportExtension by lazy {
        project.objects.SwiftExportExtension(
            project.dependencies,
        )
    }

    /**
     * Whether Swift Export was requested for this project through the [swiftExport] DSL.
     */
    internal var isSwiftExportRequested: Boolean = false
        private set

    /*
    The members below are intentionally not marked with @ExperimentalSwiftExportDsl: the `swiftExport {}` extension used
    to be accessible through the accessors Gradle generates for it, which never required an opt-in.
     */

    /**
     * An *experimental* plugin DSL extension to configure Swift Export.
     *
     * Swift Export is a part of the Kotlin toolset designed to generate Swift code from Kotlin source files.
     *
     * Accessing this property causes Swift Export to be requested for this project and the corresponding tasks
     * to be created.
     *
     * This DSL is deprecated in favour of `export { swift { } }`:
     *
     * ```kotlin
     * // Before
     * kotlin {
     *     swiftExport {
     *         moduleName = "Shared"
     *         flattenPackage = "com.example.shared"
     *     }
     * }
     *
     * // After
     * kotlin {
     *     export {
     *         swift {
     *             moduleName = "Shared"
     *             rootPackage = "com.example.shared"
     *             xcodeIntegration()
     *         }
     *     }
     * }
     * ```
     *
     * `flattenPackage` is renamed to `rootPackage`, and the Xcode integration is no longer implicit: call
     * `xcodeIntegration()` to register the task that embeds Swift Export's output into your Xcode project.
     *
     * @see org.jetbrains.kotlin.gradle.plugin.mpp.export.ExportExtension.swift
     * @since 2.1.0
     */
    @Deprecated(
        message = swiftExportDslDeprecationMessage,
        level = DeprecationLevel.WARNING,
    )
    val swiftExport: SwiftExportExtension
        get() {
            isSwiftExportRequested = true
            return swiftExportInternal
        }

    /**
     * Requests Swift Export for this project.
     *
     * Calling this function causes Swift Export to be requested for this project and the corresponding tasks
     * to be created.
     *
     * This DSL is deprecated in favour of `export { swift { xcodeIntegration() } }`:
     *
     * ```kotlin
     * // Before
     * kotlin {
     *     swiftExport()
     * }
     *
     * // After
     * kotlin {
     *     export {
     *         swift {
     *             xcodeIntegration()
     *         }
     *     }
     * }
     * ```
     *
     * @since 2.1.0
     */
    @Deprecated(
        message = swiftExportDslDeprecationMessage,
        level = DeprecationLevel.WARNING,
    )
    fun swiftExport() {
        isSwiftExportRequested = true
    }

    /**
     * Requests and configures Swift Export for this project.
     *
     * Calling this function causes Swift Export to be requested for this project and the corresponding tasks
     * to be created.
     *
     * This DSL is deprecated in favour of `export { swift { } }`:
     *
     * ```kotlin
     * // Before
     * kotlin {
     *     swiftExport {
     *         moduleName = "Shared"
     *         flattenPackage = "com.example.shared"
     *     }
     * }
     *
     * // After
     * kotlin {
     *     export {
     *         swift {
     *             moduleName = "Shared"
     *             rootPackage = "com.example.shared"
     *             xcodeIntegration()
     *         }
     *     }
     * }
     * ```
     *
     * `flattenPackage` is renamed to `rootPackage`, and the Xcode integration is no longer implicit: call
     * `xcodeIntegration()` to register the task that embeds Swift Export's output into your Xcode project.
     *
     * @since 2.1.0
     */
    @Deprecated(
        message = swiftExportDslDeprecationMessage,
        level = DeprecationLevel.WARNING,
    )
    fun swiftExport(configure: SwiftExportExtension.() -> Unit) {
        // Note: `swiftExport.configure()` would resolve to SwiftExportExtension.configure() instead of this parameter.
        @Suppress("DEPRECATION")
        configure(swiftExport)
    }

    /**
     * Requests and configures Swift Export for this project.
     *
     * Calling this function causes Swift Export to be requested for this project and the corresponding tasks
     * to be created.
     *
     * This DSL is deprecated in favour of `export { swift { } }`:
     *
     * ```kotlin
     * // Before
     * kotlin {
     *     swiftExport {
     *         moduleName = "Shared"
     *         flattenPackage = "com.example.shared"
     *     }
     * }
     *
     * // After
     * kotlin {
     *     export {
     *         swift {
     *             moduleName = "Shared"
     *             rootPackage = "com.example.shared"
     *             xcodeIntegration()
     *         }
     *     }
     * }
     * ```
     *
     * `flattenPackage` is renamed to `rootPackage`, and the Xcode integration is no longer implicit: call
     * `xcodeIntegration()` to register the task that embeds Swift Export's output into your Xcode project.
     *
     * @since 2.1.0
     */
    @Deprecated(
        message = swiftExportDslDeprecationMessage,
        level = DeprecationLevel.WARNING,
    )
    @Suppress("DEPRECATION")
    fun swiftExport(configure: Action<SwiftExportExtension>) = swiftExport {
        configure.execute(this)
    }
}

private const val swiftExportDslDeprecationMessage =
    "Use the 'export { swift { } }' DSL instead. This will become an error in Kotlin 2.5.20 and will be removed in Kotlin 2.6.0."

private const val targetsExtensionDeprecationMessage =
    "Usages of this DSL are deprecated, please migrate to top-level 'kotlin {}' extension."

@Deprecated(
    message = targetsExtensionDeprecationMessage,
    level = DeprecationLevel.WARNING,
)
@KotlinGradlePluginPublicDsl
interface TargetsFromPresetExtension : NamedDomainObjectCollection<KotlinTarget>


internal fun ObjectFactory.DefaultTargetsFromPresetExtension(
    targets: NamedDomainObjectCollection<KotlinTarget>,
    project: Project,
): DefaultTargetsFromPresetExtension = newInstance(
    targets,
    project,
)

@Suppress("DEPRECATION")
internal abstract class DefaultTargetsFromPresetExtension @Inject constructor(
    val targets: NamedDomainObjectCollection<KotlinTarget>,
    val project: Project,
) : TargetsFromPresetExtension,
    NamedDomainObjectCollection<KotlinTarget> by targets

private fun KotlinTarget.isProducedFromPreset(kotlinTargetPreset: InternalKotlinTargetPreset<*>): Boolean =
    internal.targetPreset == kotlinTargetPreset

internal fun <T : KotlinTarget> DefaultKotlinTargetContainerWithPresetFunctions.configureOrCreate(
    targetName: String,
    targetPreset: InternalKotlinTargetPreset<T>,
    project: Project,
    configure: T.() -> Unit = {},
): T {
    val existingTarget = targets.findByName(targetName)
    when {
        existingTarget?.isProducedFromPreset(targetPreset) ?: false -> {
            @Suppress("UNCHECKED_CAST")
            configure(existingTarget as T)
            return existingTarget
        }

        existingTarget == null -> {
            val newTarget = targetPreset.createTargetInternal(targetName)
            targets.add(newTarget)
            configure(newTarget)
            return newTarget
        }

        else -> {
            if (targetName == "android" &&
                targets.findByName(targetName) != null &&
                project.plugins.hasPlugin("com.android.kotlin.multiplatform.library")) {
                // FATAL
                project.reportDiagnosticOncePerBuild(
                    KotlinToolingDiagnostics.KMPAndroidTargetIsIncompatibleWithTheNewAgpKMPPlugin(
                        IllegalStateException("Invalid KMP 'androidTarget' target instantiation")
                    )
                )
            }

            // FIXME: KT-71529 - check if this diagnostic is actually reachable and cover with tests or remove
            throw InvalidUserCodeException(
                "The target '$targetName' already exists, but it was not created with the '${targetPreset.name}' preset. " +
                        "To configure it, access it using targets API: https://kotl.in/target-configuration"
            )
        }
    }
}

internal val KotlinMultiplatformExtension.metadataTarget get() = metadata() as KotlinMetadataTarget

internal val Iterable<KotlinTarget>.platformTargets: List<KotlinTarget> get() = filter { it !is KotlinMetadataTarget }

internal suspend fun KotlinMultiplatformExtension.awaitMetadataTarget(): KotlinMetadataTarget {
    awaitTargets()
    return metadataTarget
}

internal fun KotlinMultiplatformExtension.supportedAppleTargets() = targets
    .withType(KotlinNativeTarget::class.java)
    .matching { it.konanTarget.family.isAppleFamily }

private abstract class DefaultKotlinTargetsContainer @Inject constructor(
    objectFactory: ObjectFactory,
) : KotlinTargetsContainer {
    override val targets: NamedDomainObjectCollection<KotlinTarget> =
        objectFactory.domainObjectContainer(KotlinTarget::class.java)
}
