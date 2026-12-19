/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.packages

import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.internals.internals
import org.jetbrains.kotlin.name.FqName

/**
 * Returns the [KaPackage] with the given [fqName] if that package exists and is visible from the current use site, or `null` otherwise.
 */
context(session: KaSession)
public fun findPackage(fqName: FqName): KaPackage? {
    @OptIn(KaImplementationDetail::class)
    return internals.packageProvider.findPackage(fqName)
}

/**
 * The *root package*, which is the special package with an empty fully-qualified name.
 */
context(session: KaSession)
public val rootPackage: KaPackage
    get() {
        @OptIn(KaImplementationDetail::class)
        return internals.packageProvider.rootPackage
    }
