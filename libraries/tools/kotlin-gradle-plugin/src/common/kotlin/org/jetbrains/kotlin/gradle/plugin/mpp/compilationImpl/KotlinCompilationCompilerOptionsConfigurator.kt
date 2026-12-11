/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.mpp.compilationImpl

import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.gradle.dsl.*
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmCompilerOptionsHelper
import org.jetbrains.kotlin.gradle.dsl.KotlinNativeCompilerOptionsHelper
import org.jetbrains.kotlin.gradle.internal.targetCompilerOptions
import org.jetbrains.kotlin.gradle.plugin.mpp.*
import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion
import org.jetbrains.kotlin.gradle.plugin.mpp.compilationImpl.factory.KotlinCompilationImplFactory
import org.jetbrains.kotlin.gradle.plugin.mpp.moduleNameForCompilation
import org.jetbrains.kotlin.gradle.utils.jvmModuleName
import org.jetbrains.kotlin.gradle.utils.mapOrNull
import org.jetbrains.kotlin.gradle.utils.moduleName

internal object KotlinCompilationCompilerOptionsFromTargetConfigurator : KotlinCompilationImplFactory.PostConfigure {
    override fun configure(compilation: DecoratedKotlinCompilation<*>) {
        when (@Suppress("DEPRECATION") val compilationCompilerOptions = compilation.compilerOptions.options) {
            is KotlinJvmCompilerOptions -> compilation.useTargetJvmCompilerOptionsAsConvention(compilationCompilerOptions)
            is KotlinJsCompilerOptions -> compilation.useTargetJsCompilerOptionsAsConvention(compilationCompilerOptions)
            is KotlinNativeCompilerOptions -> {
                if (compilation.target is KotlinMetadataTarget) {
                    // Shared native compilation, for example, 'appleMain'
                    compilation.useTargetCommonCompilerOptionsAsConvention(compilationCompilerOptions)
                } else {
                    compilation.useTargetNativeCompilerOptionsAsConvention(compilationCompilerOptions)
                }
            }
            else -> {
                compilation.useTargetCommonCompilerOptionsAsConvention(compilationCompilerOptions)
                // Shared source sets are compiled with the same compiler as the JVM and JS ones
                compilation.useCompilerVersionLevelAsDefault(compilation.target.targetCompilerOptions, compilationCompilerOptions)
            }
        }
    }

    private fun DecoratedKotlinCompilation<*>.useTargetJvmCompilerOptionsAsConvention(
        jvmCompilerOptions: KotlinJvmCompilerOptions
    ) {
        val targetCompilerOptions = requireTargetCompilerOptionsType<KotlinJvmCompilerOptions>()

        KotlinJvmCompilerOptionsHelper.syncOptionsAsConvention(
            targetCompilerOptions,
            jvmCompilerOptions
        )

        jvmCompilerOptions.moduleName.convention(
            moduleNameForCompilation(
                compilationName,
                targetCompilerOptions.moduleName
            ).orElse(
                project.jvmModuleName(
                    moduleNameForCompilation(project.baseModuleName()),
                    project.kotlinExtension.compilerVersion
                )
            )
        )

        useCompilerVersionLevelAsDefault(targetCompilerOptions, jvmCompilerOptions)
    }

    /**
     * Native compilations are left out: they always use the compiler of the plugin's version.
     */
    private fun DecoratedKotlinCompilation<*>.useCompilerVersionLevelAsDefault(
        targetCompilerOptions: KotlinCommonCompilerOptions,
        compilerOptions: KotlinCommonCompilerOptions,
    ) {
        val compilerLanguageLevel = project.compilerVersionLanguageLevel()
        compilerOptions.languageVersion.convention(
            targetCompilerOptions.languageVersion.orElse(compilerLanguageLevel)
        )
        compilerOptions.apiVersion.convention(
            targetCompilerOptions.apiVersion.orElse(
                compilerLanguageLevel.zip(compilerOptions.languageVersion, ::defaultApiLevel)
            )
        )
    }

    /** API does not exceed LV, same default in toLanguageVersionSettings next to [org.jetbrains.kotlin.cli.common.arguments.CommonCompilerArgumentsConfigurator]. */
    private fun defaultApiLevel(compilerLevel: KotlinVersion, languageLevel: KotlinVersion): KotlinVersion =
        minOf(compilerLevel, languageLevel)

    /** Empty on KGP's or unknown level, then compiler uses its LATEST_STABLE, see [org.jetbrains.kotlin.cli.common.arguments.CommonCompilerArgumentsConfigurator]. */
    private fun Project.compilerVersionLanguageLevel(): Provider<KotlinVersion> =
        kotlinExtension.compilerVersion.mapOrNull(providers) { compilerVersion ->
            // The plugin's own version defaults to the bundled compiler, whose default language level is its LATEST_STABLE.
            // Pinning the level of this version would wrongly override a compiler whose LATEST_STABLE is already higher,
            // e.g. a 2.5.20-dev compiler with LATEST_STABLE bumped to 2.6.
            if (compilerVersion == getKotlinPluginVersion()) return@mapOrNull null
            KotlinVersion.entries
                .firstOrNull { compilerVersion.startsWith("${it.version}.") }
                ?.takeIf { it != KotlinVersion.DEFAULT }
        }

    private fun DecoratedKotlinCompilation<*>.useTargetJsCompilerOptionsAsConvention(
        jsCompilerOptions: KotlinJsCompilerOptions
    ) {
        // Ignoring legacy JS target
        if (target is KotlinWithJavaTarget<*, *>) return

        val targetCompilerOptions = requireTargetCompilerOptionsType<KotlinJsCompilerOptions>()

        KotlinJsCompilerOptionsHelper.syncOptionsAsConvention(
            targetCompilerOptions,
            jsCompilerOptions
        )

        jsCompilerOptions.moduleName.convention(
            moduleNameForCompilation(
                compilationName,
                targetCompilerOptions.moduleName
            ).orElse(
                project.moduleName(
                    moduleNameForCompilation(project.baseModuleName())
                )
            )
        )

        useCompilerVersionLevelAsDefault(targetCompilerOptions, jsCompilerOptions)
    }

    private fun DecoratedKotlinCompilation<*>.useTargetNativeCompilerOptionsAsConvention(
        nativeCompilerOptions: KotlinNativeCompilerOptions
    ) {
        val targetCompilerOptions = requireTargetCompilerOptionsType<KotlinNativeCompilerOptions>()

        KotlinNativeCompilerOptionsHelper.syncOptionsAsConvention(
            targetCompilerOptions,
            nativeCompilerOptions
        )

        nativeCompilerOptions.moduleName.convention(
            moduleNameForCompilation(
                compilationName,
                targetCompilerOptions.moduleName
            )
        )
    }

    private fun DecoratedKotlinCompilation<*>.useTargetCommonCompilerOptionsAsConvention(
        commonCompilerOptions: KotlinCommonCompilerOptions
    ) {
        KotlinCommonCompilerOptionsHelper.syncOptionsAsConvention(
            target.targetCompilerOptions,
            commonCompilerOptions
        )
    }

    private inline fun <reified T : KotlinCommonCompilerOptions> DecoratedKotlinCompilation<*>.requireTargetCompilerOptionsType(): T {
        val targetCompilerOptions = compilation.target.targetCompilerOptions
        require(targetCompilerOptions is T) {
            "${compilation.compilationName} target ${compilation.target.name}:${compilation.target::class.qualifiedName} has incorrect 'compilerOptions' type " +
                    "${targetCompilerOptions::class.qualifiedName}"
        }

        return targetCompilerOptions
    }
}
