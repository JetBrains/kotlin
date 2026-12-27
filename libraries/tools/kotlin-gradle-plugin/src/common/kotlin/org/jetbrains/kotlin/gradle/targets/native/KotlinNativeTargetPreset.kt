/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

// Old package for compatibility
@file:Suppress("PackageDirectoryMismatch")

package org.jetbrains.kotlin.gradle.plugin.mpp

import org.gradle.api.Project
import org.gradle.api.attributes.AttributeCompatibilityRule
import org.gradle.api.attributes.CompatibilityCheckDetails
import org.jetbrains.kotlin.gradle.internal.properties.nativeProperties
import org.jetbrains.kotlin.gradle.plugin.AbstractKotlinTargetConfigurator
import org.jetbrains.kotlin.gradle.plugin.KotlinNativeTargetConfigurator
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.Companion.kotlinPropertiesProvider
import org.jetbrains.kotlin.gradle.plugin.internal.KotlinProjectSharedDataProvider
import org.jetbrains.kotlin.gradle.plugin.internal.kotlinSecondaryVariantsDataSharing
import org.jetbrains.kotlin.gradle.targets.android.internal.InternalKotlinTargetPreset
import org.jetbrains.kotlin.gradle.targets.native.internal.getOrRegisterDownloadKotlinNativeDistributionTask
import org.jetbrains.kotlin.gradle.targets.native.internal.setupCInteropCommonizerDependencies
import org.jetbrains.kotlin.gradle.targets.native.tasks.registerSdkBindingsTask
import org.jetbrains.kotlin.gradle.utils.SingleActionPerProject
import org.jetbrains.kotlin.gradle.utils.lenient
import org.jetbrains.kotlin.gradle.utils.setupNativeCompiler
import org.jetbrains.kotlin.konan.target.HostManager
import org.jetbrains.kotlin.konan.target.KonanTarget
import org.jetbrains.kotlin.konan.target.NativeCustomSdk

internal abstract class AbstractKotlinNativeTargetPreset<T : KotlinNativeTarget>(
    override val name: String,
    val project: Project,
    val konanTarget: KonanTarget,
) : InternalKotlinTargetPreset<T> {

    init {
        // This is required to obtain Kotlin/Native home in the IDE plugin:
        setupNativeHomePrivateProperty()
    }

    private fun setupNativeHomePrivateProperty() = with(project) {
        if (!extensions.extraProperties.has(KOTLIN_NATIVE_HOME_PRIVATE_PROPERTY))
            extensions.extraProperties.set(
                KOTLIN_NATIVE_HOME_PRIVATE_PROPERTY,
                nativeProperties.actualNativeHomeDirectory.get().absolutePath
            )
    }

    protected abstract fun createTargetConfigurator(): AbstractKotlinTargetConfigurator<T>

    protected abstract fun instantiateTarget(name: String): T

    override fun createTargetInternal(name: String): T {
        if (!project.nativeProperties.isToolchainEnabled.get()) {
            @Suppress("DEPRECATION")
            project.setupNativeCompiler(konanTarget)
        }

        val result = instantiateTarget(name).apply {
            targetName = name
            disambiguationClassifier = name
            targetPreset = this@AbstractKotlinNativeTargetPreset

            val compilationFactory = KotlinNativeCompilationFactory(this)
            compilations = project.objects.domainObjectContainer(compilationFactory.itemClass, compilationFactory)
        }

        createTargetConfigurator().configureTarget(result)

        SingleActionPerProject.run(project, "setupCInteropDependencies") {
            project.getOrRegisterDownloadKotlinNativeDistributionTask()
            project.setupCInteropCommonizerDependencies()
        }

        return result
    }

    companion object {
        private const val KOTLIN_NATIVE_HOME_PRIVATE_PROPERTY = "konanHome"
    }

}

internal open class KotlinNativeTargetPreset(name: String, project: Project, konanTarget: KonanTarget) :
    AbstractKotlinNativeTargetPreset<KotlinNativeTarget>(name, project, konanTarget) {

    override fun createTargetConfigurator(): AbstractKotlinTargetConfigurator<KotlinNativeTarget> =
        KotlinNativeTargetConfigurator()

    override fun instantiateTarget(name: String): KotlinNativeTarget {
        return project.objects.newInstance(KotlinNativeTarget::class.java, project, konanTarget)
    }
}

internal class CustomSdkTargetPreset(project: Project, val sdk: NativeCustomSdk?) :
    KotlinNativeTargetPreset("customSdk", project, sdk?.target ?: NativeCustomSdk.portableTarget) {

    override fun instantiateTarget(name: String): KotlinNativeTarget {
        SingleActionPerProject.run(project, "customSdkCompatibility") {
            project.dependencies.attributesSchema.attribute(KotlinNativeTarget.konanTargetAttribute) {
                it.compatibilityRules.add(CustomSdkCompatibility::class.java)
            }
        }
        return super.instantiateTarget(name)
    }

    override fun createTargetInternal(name: String): KotlinNativeTarget =
        super.createTargetInternal(name).apply { registerSdkBindingsTask() }

    // A concrete SDK can also consume portable KLIBs. Its attribute contains the ID and the ABI version.
    class CustomSdkCompatibility : AttributeCompatibilityRule<String> {
        override fun execute(details: CompatibilityCheckDetails<String>) {
            if (details.producerValue == NativeCustomSdk.PORTABLE_TARGET &&
                details.consumerValue?.startsWith("${NativeCustomSdk.PORTABLE_TARGET}.") == true
            ) {
                details.compatible()
            }
        }
    }
}

internal open class KotlinNativeTargetWithHostTestsPreset(name: String, project: Project, konanTarget: KonanTarget) :
    AbstractKotlinNativeTargetPreset<KotlinNativeTargetWithHostTests>(name, project, konanTarget) {

    override fun createTargetConfigurator(): AbstractKotlinTargetConfigurator<KotlinNativeTargetWithHostTests> =
        KotlinNativeTargetConfigurator()

    override fun instantiateTarget(name: String): KotlinNativeTargetWithHostTests =
        project.objects.newInstance(KotlinNativeTargetWithHostTests::class.java, project, konanTarget)
}

internal open class KotlinNativeTargetWithSimulatorTestsPreset(name: String, project: Project, konanTarget: KonanTarget) :
    AbstractKotlinNativeTargetPreset<KotlinNativeTargetWithSimulatorTests>(name, project, konanTarget) {

    override fun createTargetConfigurator(): AbstractKotlinTargetConfigurator<KotlinNativeTargetWithSimulatorTests> =
        KotlinNativeTargetConfigurator()

    override fun instantiateTarget(name: String): KotlinNativeTargetWithSimulatorTests =
        project.objects.newInstance(KotlinNativeTargetWithSimulatorTests::class.java, project, konanTarget)
}

internal val KonanTarget.isCurrentHost: Boolean
    get() = this == HostManager.hostOrNull

/**
 * Returns whether klib compilation is allowed for [this]-target on the current host.
 * [enabledOnCurrentHostForBinariesCompilation] returns 'true' only if [enabledOnCurrentHostForKlibCompilation]
 * returns 'true'
 *
 * [enabledOnCurrentHostForKlibCompilation] might return 'true' in some cases where [enabledOnCurrentHostForBinariesCompilation]
 * returns 'false' (e.g.: compile a klib for iOS target on Linux when the code depends only on Kotlin Stdlib)
 *
 * Ideally, these APIs should be in [HostManager] instead of KGP-side wrappers. Refer to KT-64512 for that
 */
@Deprecated("Use crossCompilationOnCurrentHostSupported instead")
internal fun KonanTarget.enabledOnCurrentHostForKlibCompilation(
    provider: PropertiesProvider,
) = if (HostManager.hostIsSupported) {
    if (provider.enableKlibsCrossCompilation) {
        // If cross-compilation is enabled, allow compilation for all targets
        true
    } else {
        // If cross-compilation is disabled use standard HostManager enablement check
        HostManager().isEnabled(this)
    }
} else {
    false
}

internal val AbstractKotlinNativeCompilation.crossCompilationSharedData: KotlinProjectSharedDataProvider<CrossCompilationData>
    get() = project.kotlinSecondaryVariantsDataSharing.consumeCrossCompilationMetadata(
        compilation.configurations.compileDependencyConfiguration
    )

internal val AbstractKotlinNativeCompilation.crossCompilationOnCurrentHostSupported: Boolean
    get() = when (this) {
        is KotlinNativeCompilation -> target.crossCompilationOnCurrentHostSupported.getOrThrow()
        else -> HostManager.hostIsSupported
    }

// KT-81134 with a fallback to `enabledOnCurrentHostForKlibCompilation`
@Suppress("DEPRECATION")
internal val KotlinNativeTarget.publishableWithFallback: Boolean
    get() = crossCompilationOnCurrentHostSupported.lenient.getOrNull()
        ?: konanTarget.enabledOnCurrentHostForKlibCompilation(project.kotlinPropertiesProvider)

internal val KonanTarget.enabledOnCurrentHostForBinariesCompilation
    get() = if (HostManager.hostIsSupported) HostManager().isEnabled(this) else false

internal val HostManager.supportedHosts: List<String> get() = enabledByHost.keys.map { it.formattedHostName }

private val KonanTarget.formattedHostName: String
    get() = when (this) {
        KonanTarget.LINUX_X64 -> "Linux (x86_64)"
        KonanTarget.MINGW_X64 -> "Windows (x86_64)"
        KonanTarget.MACOS_ARM64 -> "macOS (arm64)"
        // Fallback for any future hosts, though the 'when' should be exhaustive
        else -> visibleName
    }
