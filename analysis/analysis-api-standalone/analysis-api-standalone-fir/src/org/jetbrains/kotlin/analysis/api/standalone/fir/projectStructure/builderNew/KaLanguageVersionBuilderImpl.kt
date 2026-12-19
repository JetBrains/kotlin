/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.builderNew

import org.jetbrains.kotlin.analysis.api.standalone.projectStructure.KaLanguageVersionBuilder
import org.jetbrains.kotlin.config.AnalysisFlag
import org.jetbrains.kotlin.config.ApiVersion
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.config.LanguageVersion
import org.jetbrains.kotlin.config.LanguageVersionSettings
import org.jetbrains.kotlin.config.LanguageVersionSettingsImpl

/**
 * Collects language version settings. Everything which isn't set explicitly is taken from [defaults]. A module builder uses the settings of
 * the project structure as its defaults, while the project structure itself has no defaults.
 *
 * The values of [defaults] are read lazily, so changes to the defaults also affect the settings which were configured earlier.
 */
internal class KaLanguageVersionBuilderImpl(private val defaults: KaLanguageVersionBuilderImpl?) : KaLanguageVersionBuilder {
    private var explicitVersion: LanguageVersion? = null
    private var explicitApiVersion: ApiVersion? = null
    private val explicitFeatures: MutableMap<LanguageFeature, LanguageFeature.State> = mutableMapOf()
    private val explicitFlags: MutableMap<AnalysisFlag<*>, Any?> = mutableMapOf()

    override var version: LanguageVersion
        get() = explicitVersion ?: defaults?.version ?: LanguageVersion.LATEST_STABLE
        set(value) {
            explicitVersion = value
        }

    /**
     * Without an explicit API version in this builder or in [defaults], the API version follows the effective [version], so setting only
     * the [version] of a module doesn't result in an API version greater than it.
     */
    override var apiVersion: ApiVersion
        get() = findExplicitApiVersion() ?: ApiVersion.createByLanguageVersion(version)
        set(value) {
            explicitApiVersion = value
        }

    private fun findExplicitApiVersion(): ApiVersion? = explicitApiVersion ?: defaults?.findExplicitApiVersion()

    override fun enable(feature: LanguageFeature) {
        explicitFeatures[feature] = LanguageFeature.State.ENABLED
    }

    override fun disable(feature: LanguageFeature) {
        explicitFeatures[feature] = LanguageFeature.State.DISABLED
    }

    override fun enable(flag: AnalysisFlag<Boolean>) {
        explicitFlags[flag] = true
    }

    override fun disable(flag: AnalysisFlag<Boolean>) {
        explicitFlags[flag] = false
    }

    /**
     * The feature states of [defaults], overridden by the feature states set in this builder.
     */
    private fun collectFeatures(): Map<LanguageFeature, LanguageFeature.State> =
        defaults?.collectFeatures().orEmpty() + explicitFeatures

    /**
     * The flag values of [defaults], overridden by the flag values set in this builder.
     */
    private fun collectFlags(): Map<AnalysisFlag<*>, Any?> =
        defaults?.collectFlags().orEmpty() + explicitFlags

    fun build(): LanguageVersionSettings {
        val version = version
        val apiVersion = apiVersion
        require(apiVersion <= ApiVersion.createByLanguageVersion(version)) {
            "The API version $apiVersion must not be greater than the language version $version"
        }
        return LanguageVersionSettingsImpl(version, apiVersion, analysisFlags = collectFlags(), specificFeatures = collectFeatures())
    }
}
