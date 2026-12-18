/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.scopes.impl

import org.jetbrains.kotlin.config.LanguageVersionSettingsImpl
import org.jetbrains.kotlin.fir.FirImplementationDetail
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.declarations.FirResolvedImport
import org.jetbrains.kotlin.fir.declarations.builder.buildImport
import org.jetbrains.kotlin.fir.declarations.builder.buildResolvedImport
import org.jetbrains.kotlin.fir.resolve.ScopeSession
import org.jetbrains.kotlin.fir.scopes.DelicateScopeAPI
import org.jetbrains.kotlin.fir.scopes.defaultImportsProvider
import org.jetbrains.kotlin.fir.scopes.lookupDefaultStarImportsInSources
import org.jetbrains.kotlin.fir.symbols.impl.FirEnumEntrySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirVariableSymbol
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

interface DefaultStarImportingScopeMarker

class FirSingleLevelDefaultStarImportingScope(
    session: FirSession,
    scopeSession: ScopeSession,
    val priority: DefaultImportPriority,
    private val additionalExcludedImportNames: Set<FqName>
) : FirAbstractStarImportingScope(
    session, scopeSession,
    lookupInFir = session.lookupDefaultStarImportsInSources,
    additionalExcludedImportNames + session.defaultImportsProvider.excludedImports
), DefaultStarImportingScopeMarker {
    // TODO: put languageVersionSettings into FirSession?
    override val starImports: List<FirResolvedImport> = run {
        val defaultImportsProvider = session.defaultImportsProvider
        val allDefaultImports = priority.getAllDefaultImports(defaultImportsProvider, LanguageVersionSettingsImpl.DEFAULT)
        allDefaultImports
            ?.filter { it.isAllUnder }
            ?.map {
                buildResolvedImport {
                    delegate = buildImport {
                        importedFqName = it.fqName
                        isAllUnder = true
                    }
                    packageFqName = it.fqName
                }
            } ?: emptyList()
    }

    override fun processFunctionsByName(name: Name, processor: (FirNamedFunctionSymbol) -> Unit) {
        processFunctionsIfPresent(name, processor)
    }

    override fun processPropertiesByName(name: Name, processor: (FirVariableSymbol<*>) -> Unit) {
        processPropertiesIfPresent(name, processor)
    }

    internal fun processFunctionsIfPresent(name: Name, processor: (FirNamedFunctionSymbol) -> Unit): Boolean =
        processCallables(name, processor) { packageName -> provider.getTopLevelFunctionSymbols(packageName, name) }

    internal fun processPropertiesIfPresent(name: Name, processor: (FirVariableSymbol<*>) -> Unit): Boolean =
        processCallables(name, processor) { packageName -> provider.getTopLevelPropertySymbols(packageName, name) }

    private inline fun <S> processCallables(name: Name, processor: (S) -> Unit, symbolsInPackage: (FqName) -> List<S>): Boolean {
        if (!name.isSpecial && name.identifier.isEmpty()) return false

        var foundAny = false
        for (import in starImports) {
            if (isExcluded(import, name)) continue
            val symbols = symbolsInPackage(import.packageFqName)
            if (symbols.isEmpty()) continue

            foundAny = true
            for (symbol in symbols) {
                processor(symbol)
            }
        }
        return foundAny
    }

    @FirImplementationDetail
    override fun findEnumEntryWithoutResolution(name: Name): FirEnumEntrySymbol? = null

    @DelicateScopeAPI
    override fun withReplacedSessionOrNull(newSession: FirSession, newScopeSession: ScopeSession): FirSingleLevelDefaultStarImportingScope {
        return FirSingleLevelDefaultStarImportingScope(newSession, newScopeSession, priority, additionalExcludedImportNames)
    }
}
