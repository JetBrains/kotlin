/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.components

import org.jetbrains.kotlin.analysis.api.fir.KaFirSession
import org.jetbrains.kotlin.analysis.api.fir.entryPointImplementation
import org.jetbrains.kotlin.analysis.api.fir.packages.KaFirPackage
import org.jetbrains.kotlin.analysis.api.internals.KaInternalsPackageProvider
import org.jetbrains.kotlin.analysis.api.packages.KaPackage
import org.jetbrains.kotlin.name.FqName

internal class KaFirPackageProvider(
    override val analysisSessionProvider: () -> KaFirSession,
) : KaFirSessionComponent(), KaInternalsPackageProvider {
    override fun findPackage(fqName: FqName): KaPackage? = entryPointImplementation {
        val exists = analysisSession.useSitePackageProvider.doesPackageExist(fqName, analysisSession.targetPlatform)
        if (exists) KaFirPackage(fqName, analysisSession) else null
    }

    private val backingRootPackage by lazy { KaFirPackage(FqName.ROOT, analysisSession) }

    override val rootPackage: KaPackage
        get() = entryPointImplementation { backingRootPackage }
}
