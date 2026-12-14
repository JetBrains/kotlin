/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.packages

import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.lifetime.KaLifetimeOwner
import org.jetbrains.kotlin.name.FqName

/**
 * A package as seen from the use-site module of the analysis session.
 *
 * A package is a namespace which is formed by the files of any number of modules.
 * Its members are available through [packageScope][org.jetbrains.kotlin.analysis.api.scopes.packageScope].
 *
 * Two [KaPackage]s are equal when their [fqName]s are equal.
 * A package is a view of the analysis session it comes from:
 * packages with equal names from different sessions can have different visible contents.
 */
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaPackage : KaLifetimeOwner {
    /**
     * The package's fully qualified name.
     */
    public val fqName: FqName
}
