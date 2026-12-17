/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.projectStructure

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail

/**
 * Configures a [script module][org.jetbrains.kotlin.analysis.api.projectStructure.KaScriptModule]
 * declared with [KaProjectStructureBuilder.scriptModule].
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaScriptModuleBuilder : KaModuleBuilder {
    /**
     * Configures the language version settings of the script in [init]. Everything which the script doesn't set is taken from the
     * [project structure's defaults][KaProjectStructureBuilder.defaultLanguageVersion].
     *
     * [languageVersion] can be called several times. All calls configure the same settings.
     */
    public fun languageVersion(init: KaLanguageVersionBuilder.() -> Unit)
}
