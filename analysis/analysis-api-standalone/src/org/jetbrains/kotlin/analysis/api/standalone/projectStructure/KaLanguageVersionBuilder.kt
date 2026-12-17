/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.projectStructure

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.config.AnalysisFlag
import org.jetbrains.kotlin.config.ApiVersion
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.config.LanguageVersion

/**
 * Configures the language version settings in
 * [KaEnvironmentBuilder.projectStructure][org.jetbrains.kotlin.analysis.api.standalone.KaEnvironmentBuilder.projectStructure].
 *
 * #### Example
 *
 * ```
 * projectStructure {
 *     defaultLanguageVersion {
 *         version = LanguageVersion.KOTLIN_2_2
 *         enable(LanguageFeature.ContextParameters)
 *         enable(AnalysisFlags.allowKotlinPackage)
 *     }
 *
 *     sourceModule("main") {
 *         // Uses the defaults, and additionally disables `ReturnValueCheckerIsStable`.
 *         languageVersion {
 *             disable(LanguageFeature.ReturnValueCheckerIsStable)
 *         }
 *     }
 * }
 * ```
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaLanguageVersionBuilder {
    /**
     * The language version. The default is the latest stable language version.
     */
    public var version: LanguageVersion

    /**
     * The API version, which limits the standard library API that can be used. The default is the API version of the [version].
     *
     * When the environment is built, an [IllegalArgumentException] is thrown if the API version is greater than the [version].
     */
    public var apiVersion: ApiVersion

    /**
     * Enables [feature] regardless of whether the [version] enables it by default. Overrides an earlier [disable] of the same feature.
     */
    public fun enable(feature: LanguageFeature)

    /**
     * Disables [feature] regardless of whether the [version] enables it by default. Overrides an earlier [enable] of the same feature.
     */
    public fun disable(feature: LanguageFeature)

    /**
     * Enables the boolean analysis [flag], such as `AnalysisFlags.allowKotlinPackage`. Overrides an earlier [disable] of the same flag.
     *
     * The Analysis API sets a few flags on its own, which can't be changed. For example, `suppressMissingBuiltinsError` is always enabled.
     */
    public fun enable(flag: AnalysisFlag<Boolean>)

    /**
     * Disables the boolean analysis [flag]. This matters for flags which are enabled by default, such as
     * `AnalysisFlags.expandTypeAliasesInTypeResolution`. Overrides an earlier [enable] of the same flag.
     */
    public fun disable(flag: AnalysisFlag<Boolean>)
}
