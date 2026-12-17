/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.projectStructure

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.config.LanguageVersionSettings

/**
 * Configures a [script module][org.jetbrains.kotlin.analysis.api.projectStructure.KaScriptModule]
 * declared with [KaProjectStructureBuilder.scriptModule].
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaScriptModuleBuilder : KaModuleBuilder {
    /**
     * The language version settings of the script. The default is the latest stable language version with the latest API version.
     */
    public var languageVersionSettings: LanguageVersionSettings
}
