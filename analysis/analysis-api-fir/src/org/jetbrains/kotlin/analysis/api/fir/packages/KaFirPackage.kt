/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.packages

import org.jetbrains.kotlin.analysis.api.fir.KaFirSession
import org.jetbrains.kotlin.analysis.api.fir.KaFirSessionBoundOwner
import org.jetbrains.kotlin.analysis.api.fir.entryPointImplementation
import org.jetbrains.kotlin.analysis.api.packages.KaPackage
import org.jetbrains.kotlin.analysis.api.symbols.KaPackageSymbol
import org.jetbrains.kotlin.name.FqName

internal class KaFirPackage(
    private val backingFqName: FqName,
    override val analysisSession: KaFirSession,
) : KaPackage, KaFirSessionBoundOwner {
    override val fqName: FqName
        get() = entryPointImplementation { backingFqName }

    @Suppress("DEPRECATION")
    fun toPackageSymbol(): KaPackageSymbol = entryPointImplementation {
        analysisSession.firSymbolBuilder.createPackageSymbol(backingFqName)
    }

    override fun equals(other: Any?): Boolean = this === other || other is KaFirPackage && other.backingFqName == backingFqName
    override fun hashCode(): Int = backingFqName.hashCode()
    override fun toString(): String = "KaFirPackage($backingFqName)"
}
