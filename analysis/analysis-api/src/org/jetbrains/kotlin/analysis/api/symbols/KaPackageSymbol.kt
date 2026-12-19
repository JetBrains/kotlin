/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.symbols

import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.lifetime.withValidityAssertion
import org.jetbrains.kotlin.analysis.api.symbols.pointers.KaSymbolPointer
import org.jetbrains.kotlin.name.FqName

/**
 * [KaPackageSymbol] represents a package as a symbol.
 *
 * A package is not a declaration: it is formed by the files of any number of modules and has no single source element.
 * That is why packages are represented by [KaPackage][org.jetbrains.kotlin.analysis.api.packages.KaPackage]
 * outside of the symbol hierarchy.
 *
 * Until [KaPackageSymbol] is removed, some endpoints still return it, such as `resolveToSymbols()` for a reference to a package.
 * To get the [KaPackage][org.jetbrains.kotlin.analysis.api.packages.KaPackage] of such a symbol,
 * call [findPackage][org.jetbrains.kotlin.analysis.api.packages.findPackage] with its [fqName].
 * To get the PSI of a package, call `JavaPsiFacade.findPackage()` with its qualified name.
 */
@Deprecated(
    message = "Packages are not declarations, so they are represented by 'org.jetbrains.kotlin.analysis.api.packages.KaPackage' " +
            "instead of a symbol.",
    level = DeprecationLevel.WARNING,
)
@SubclassOptInRequired(KaImplementationDetail::class)
public abstract class KaPackageSymbol : KaSymbol {
    /**
     * The package's fully qualified name.
     */
    public abstract val fqName: FqName

    @Suppress("DEPRECATION")
    abstract override fun createPointer(): KaSymbolPointer<KaPackageSymbol>

    //region Implementation details
    final override val location: KaSymbolLocation
        get() = withValidityAssertion { KaSymbolLocation.TOP_LEVEL }
    //endregion
}
