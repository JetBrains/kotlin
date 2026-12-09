/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.sessions

import com.intellij.openapi.components.serviceOrNull
import org.jetbrains.kotlin.analysis.api.projectStructure.KaScriptModule
import org.jetbrains.kotlin.analysis.low.level.api.fir.LLFirInternals
import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrar

/**
 * Provides the FIR extensions required to analyze a script.
 * The service is mandatory only for platforms that analyze scripts.
 */
@LLFirInternals
interface LLFirScriptExtensionRegistrarProvider {
    fun getExtensionRegistrars(module: KaScriptModule): List<FirExtensionRegistrar>

    @LLFirInternals
    companion object {
        val instance: LLFirScriptExtensionRegistrarProvider
            get() = serviceOrNull<LLFirScriptExtensionRegistrarProvider>()
                ?: error("Script analysis requires '${LLFirScriptExtensionRegistrarProvider::class.simpleName}', which is not registered")
    }
}
