/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.mpp.compilationImpl

import org.jetbrains.kotlin.gradle.dsl.KotlinCommonCompilerOptions
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinMetadataTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.compilationImpl.factory.KotlinCompilationImplFactory
import org.jetbrains.kotlin.gradle.plugin.sources.DefaultLanguageSettingsBuilder
import org.jetbrains.kotlin.gradle.plugin.sources.internal
import org.jetbrains.kotlin.konan.target.NativeCustomSdk

/**
 * Wires compilations compiler options into source sets [org.jetbrains.kotlin.gradle.plugin.KotlinSourceSet.languageSettings].
 */
internal object KotlinCompilationLanguageSettingsConfigurator : KotlinCompilationImplFactory.PreConfigure {
    override fun configure(compilation: KotlinCompilationImpl) {
        // Ignoring non-klib common compilation as it reuses defaultSourceSet with klib common compilation
        if (compilation.platformType == KotlinPlatformType.common &&
            compilation.name == KotlinCompilation.MAIN_COMPILATION_NAME
        ) return

        val languageSettingsBuilder = (compilation.defaultSourceSet.languageSettings as DefaultLanguageSettingsBuilder)
        if (languageSettingsBuilder.compilationCompilerOptions.isCompleted) {
            if (compilation.portableSdkOptionsForMetadata != null) return
            compilation.target.project.logger.warn(
                "Compiler options for compilation ${compilation.name} default source set ${compilation.defaultSourceSet.name} " +
                        "'languageSettings' was already set!"
            )
            return
        }

        @Suppress("DEPRECATION")
        languageSettingsBuilder
            .compilationCompilerOptions
            .complete(compilation.compilerOptions.options)
    }
}

/**
 * A portable SDK leaf has both a platform compilation and a metadata compilation.
 * The former owns the source set's language settings. The latter must inherit them
 * without replacing the source of those settings or sharing the native module name.
 */
internal val KotlinCompilation<*>.portableSdkOptionsForMetadata: KotlinCommonCompilerOptions?
    get() {
        if (target !is KotlinMetadataTarget) return null
        val owner = defaultSourceSet.internal.compilations.firstOrNull {
            it.defaultSourceSet == defaultSourceSet && (it.target as? KotlinNativeTarget)?.konanTarget == NativeCustomSdk.portableTarget
        }
        @Suppress("DEPRECATION")
        return owner?.compilerOptions?.options
    }
