/*
 * Copyright 2010-2018 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.resolve.providers.impl

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.NoMutableState
import org.jetbrains.kotlin.fir.caches.FirCache
import org.jetbrains.kotlin.fir.caches.createCache
import org.jetbrains.kotlin.fir.caches.firCachesFactory
import org.jetbrains.kotlin.fir.caches.getValue
import org.jetbrains.kotlin.fir.resolve.providers.FirCompositeCachedSymbolNamesProvider
import org.jetbrains.kotlin.fir.resolve.providers.FirSymbolNamesProvider
import org.jetbrains.kotlin.fir.resolve.providers.FirSymbolProvider
import org.jetbrains.kotlin.fir.resolve.providers.FirSymbolProviderInternals
import org.jetbrains.kotlin.fir.resolve.providers.impl.FirSyntheticFunctionInterfaceProviderBase.Companion.isNameForFunctionClass
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

@NoMutableState
class FirCachingCompositeSymbolProvider(
    session: FirSession,
    val providers: List<FirSymbolProvider>,
    // This property is necessary just to make sure we don't use the hack at `createCopyWithCleanCaches` more than once or in cases
    // we are not assumed to use it.
    private val expectedCachesToBeCleanedOnce: Boolean = false,
) : FirSymbolProvider(session) {

    private val classLikeCache: FirCache<ClassId, FirClassLikeSymbol<*>?, Nothing?> =session.firCachesFactory.createCache(::computeClass)
    private val topLevelCallableCache: FirCache<CallableId, List<FirCallableSymbol<*>>, Nothing?> = session.firCachesFactory.createCache(::computeTopLevelCallables)
    private val topLevelFunctionCache: FirCache<CallableId, List<FirNamedFunctionSymbol>, Nothing?> = session.firCachesFactory.createCache(::computeTopLevelFunctions)
    private val topLevelPropertyCache: FirCache<CallableId, List<FirPropertySymbol>, Nothing?> = session.firCachesFactory.createCache(::computeTopLevelProperties)
    private val packageCache: FirCache<FqName, Boolean, Nothing?> = session.firCachesFactory.createCache(::computePackage)

    override val symbolNamesProvider: FirSymbolNamesProvider = object : FirCompositeCachedSymbolNamesProvider(
        session,
        providers.map { it.symbolNamesProvider },
    ) {
        override fun computeTopLevelClassifierNames(packageFqName: FqName): Set<Name>? =
            super.computeTopLevelClassifierNames(packageFqName).also {
                ensureNotNull(it) { "classifier names in package $packageFqName" }
            }

        override val hasSpecificCallablePackageNamesComputation: Boolean get() = true

        override fun computePackageNamesWithTopLevelCallables(): Set<String>? =
            super.computePackageNamesWithTopLevelCallables().also {
                ensureNotNull(it) { "package names with top-level callables" }
            }

        override fun computeTopLevelCallableNames(packageFqName: FqName): Set<Name>? =
            super.computeTopLevelCallableNames(packageFqName).also {
                ensureNotNull(it) { "callable names in package $packageFqName" }
            }

        @OptIn(FirSymbolProviderInternals::class)
        override fun mayHaveSyntheticFunctionType(classId: ClassId): Boolean {
            // We know that `session` is the same as the sessions of all `providers`, so we can take a shortcut here.
            return classId.isNameForFunctionClass(session)
        }

        // The compiler does not compute classifier and general package name sets because it is too expensive, so we can disable them.
        // `FirCachingCompositeSymbolProvider` is only used by the compiler.
        override fun computePackageNames(): Set<String>? = null
        override fun computePackageNamesWithTopLevelClassifiers(): Set<String>? = null

        override val hasSpecificClassifierPackageNamesComputation: Boolean get() = false

        // Avoid cache accesses.
        override fun getPackageNames(): Set<String>? = null
        override fun getPackageNamesWithTopLevelClassifiers(): Set<String>? = null

        override fun getTopLevelClassifierNamesInPackage(packageFqName: FqName): Set<Name>? =
            super.getTopLevelClassifierNamesInPackageSkippingPackageCheck(packageFqName)
    }

    private inline fun ensureNotNull(v: Any?, representation: () -> String) {
        require(v != null || expectedCachesToBeCleanedOnce) {
            "${representation()} is expected to be not null in CLI"
        }
    }

    // Unfortunately, this is a part of a hack for overcoming the problem of plugin's generated entities
    // (for more details see its usage at org.jetbrains.kotlin.fir.resolve.transformers.plugin.FirCompilerRequiredAnnotationsResolveProcessor.afterPhase)
    @FirSymbolProviderInternals
    fun createCopyWithCleanCaches(): FirCachingCompositeSymbolProvider {
        require(expectedCachesToBeCleanedOnce) { "Unexpected caches clearing" }
        return FirCachingCompositeSymbolProvider(session, providers, expectedCachesToBeCleanedOnce = false)
    }

    override fun getTopLevelCallableSymbols(packageFqName: FqName, name: Name): List<FirCallableSymbol<*>> {
        if (!symbolNamesProvider.mayHaveTopLevelCallable(packageFqName, name)) return emptyList()
        return topLevelCallableCache.getValue(CallableId(packageFqName, name))
    }

    @FirSymbolProviderInternals
    override fun getTopLevelCallableSymbolsTo(destination: MutableList<FirCallableSymbol<*>>, packageFqName: FqName, name: Name) {
        destination += getTopLevelCallableSymbols(packageFqName, name)
    }

    override fun getTopLevelFunctionSymbols(packageFqName: FqName, name: Name): List<FirNamedFunctionSymbol> {
        if (!symbolNamesProvider.mayHaveTopLevelCallable(packageFqName, name)) return emptyList()
        return topLevelFunctionCache.getValue(CallableId(packageFqName, name))
    }

    @FirSymbolProviderInternals
    override fun getTopLevelFunctionSymbolsTo(destination: MutableList<FirNamedFunctionSymbol>, packageFqName: FqName, name: Name) {
        destination += getTopLevelFunctionSymbols(packageFqName, name)
    }

    override fun getTopLevelPropertySymbols(packageFqName: FqName, name: Name): List<FirPropertySymbol> {
        if (!symbolNamesProvider.mayHaveTopLevelCallable(packageFqName, name)) return emptyList()
        return topLevelPropertyCache.getValue(CallableId(packageFqName, name))
    }

    @FirSymbolProviderInternals
    override fun getTopLevelPropertySymbolsTo(destination: MutableList<FirPropertySymbol>, packageFqName: FqName, name: Name) {
        destination += getTopLevelPropertySymbols(packageFqName, name)
    }

    override fun hasPackage(fqName: FqName): Boolean {
        return packageCache.getValue(fqName)
    }

    override fun getClassLikeSymbolByClassId(classId: ClassId): FirClassLikeSymbol<*>? {
        if (!symbolNamesProvider.mayHaveTopLevelClassifier(classId)) return null
        return classLikeCache.getValue(classId)
    }

    @OptIn(FirSymbolProviderInternals::class)
    private fun computeTopLevelCallables(callableId: CallableId): List<FirCallableSymbol<*>> = buildList {
        providers.forEach { it.getTopLevelCallableSymbolsTo(this, callableId.packageName, callableId.callableName) }
    }

    @OptIn(FirSymbolProviderInternals::class)
    private fun computeTopLevelFunctions(callableId: CallableId): List<FirNamedFunctionSymbol> = buildList {
        providers.forEach { it.getTopLevelFunctionSymbolsTo(this, callableId.packageName, callableId.callableName) }
    }

    @OptIn(FirSymbolProviderInternals::class)
    private fun computeTopLevelProperties(callableId: CallableId): List<FirPropertySymbol> = buildList {
        providers.forEach { it.getTopLevelPropertySymbolsTo(this, callableId.packageName, callableId.callableName) }
    }

    private fun computePackage(it: FqName): Boolean =
        providers.any { provider -> provider.hasPackage(it) }

    private fun computeClass(classId: ClassId): FirClassLikeSymbol<*>? =
        providers.firstNotNullOfOrNull { provider -> provider.getClassLikeSymbolByClassId(classId) }

    @FirSymbolProviderInternals
    override fun clearInsignificantCaches() {
        providers.forEach { it.clearInsignificantCaches() }
    }
}
