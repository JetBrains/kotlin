/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.extensions

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail

/**
 * The common supertype of the functional interfaces which declare simple extensions in [KaExtensionsBuilder].
 *
 * A simple extension consists of a single function, so it can be declared with a lambda, for example, with
 * [KaExtensionsBuilder.resolveExtensionProvider]. When the environment is built, the extension is converted into the corresponding
 * Analysis API extension and registered in the environment's project.
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaAnalysisApiExtension
