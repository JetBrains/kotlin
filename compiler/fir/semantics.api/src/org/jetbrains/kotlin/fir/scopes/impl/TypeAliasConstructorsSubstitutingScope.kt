/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.scopes.impl

import org.jetbrains.kotlin.config.AnalysisFlags
import org.jetbrains.kotlin.fir.FirImplementationDetail
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.FirSessionComponent
import org.jetbrains.kotlin.fir.caches.FirCache
import org.jetbrains.kotlin.fir.caches.firCachesFactory
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.declarations.builder.buildConstructedClassTypeParameterRef
import org.jetbrains.kotlin.fir.declarations.builder.buildConstructor
import org.jetbrains.kotlin.fir.declarations.builder.buildReceiverParameter
import org.jetbrains.kotlin.fir.declarations.builder.buildValueParameterCopy
import org.jetbrains.kotlin.fir.expressions.builder.buildExpressionStub
import org.jetbrains.kotlin.fir.languageVersionSettings
import org.jetbrains.kotlin.fir.resolve.ScopeSession
import org.jetbrains.kotlin.fir.resolve.defaultType
import org.jetbrains.kotlin.fir.resolve.fullyExpandedType
import org.jetbrains.kotlin.fir.resolve.providers.firProvider
import org.jetbrains.kotlin.fir.resolve.scope
import org.jetbrains.kotlin.fir.resolve.substitution.ConeSubstitutor
import org.jetbrains.kotlin.fir.scopes.CallableCopyTypeCalculator
import org.jetbrains.kotlin.fir.scopes.DelicateScopeAPI
import org.jetbrains.kotlin.fir.scopes.FirScope
import org.jetbrains.kotlin.fir.scopes.FirTypeScope
import org.jetbrains.kotlin.fir.symbols.impl.*
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.fir.unwrapFakeOverrides

// See KT-86428, KT-92047, KT-92053 for examples of problematic uses
@RequiresOptIn("When using declarations marked by DelicateConstructorApi, don't forget to consider SAM constructors.")
annotation class DelicateConstructorApi

private object TypeAliasConstructorInfoKey : FirDeclarationDataKey()

data class TypeAliasConstructorInfo<T : FirFunction>(
    val originalConstructor: T,
    val typeAliasSymbol: FirTypeAliasSymbol,
    val substitutor: ConeSubstitutor?,
) {
    override fun toString(): String {
        return "TypeAliasConstructorInfo(originalConstructor=${originalConstructor.symbol}, typeAliasSymbol=$typeAliasSymbol, substitutor=$substitutor)"
    }
}

@DelicateConstructorApi
var <T : FirFunction> T.typeAliasConstructorInfo: TypeAliasConstructorInfo<T>? by FirDeclarationDataRegistry.data(TypeAliasConstructorInfoKey)

@DelicateConstructorApi
val FirFunctionSymbol<*>.typeAliasConstructorInfo: TypeAliasConstructorInfo<*>?
    get() = fir.typeAliasConstructorInfo

/**
 * The function whose contract applies to calls of this function.
 *
 * Neither typealiased constructors nor substitution and intersection fake overrides copy the contract of their original,
 * so it should be taken from the original. The original of a typealiased constructor may be a substitution override,
 * but never vice versa, so the typealiased constructor is unwrapped first.
 */
@OptIn(DelicateConstructorApi::class)
fun FirFunction.contractOwner(): FirFunction = (typeAliasConstructorInfo?.originalConstructor ?: this).unwrapFakeOverrides()

/**
 * @see contractOwner
 */
fun FirFunctionSymbol<*>.contractOwner(): FirFunctionSymbol<*> = fir.contractOwner().symbol

class FirTypealiasConstructorStorage(val session: FirSession) : FirSessionComponent {
    private val cachesFactory = session.firCachesFactory

    val cachedConstructors: FirCache<Pair<FirTypeAliasSymbol, FirConstructorSymbol>, FirConstructorSymbol, TypeAliasConstructorsSubstitutingScope> =
        cachesFactory.createCache { original, scope -> scope.createTypealiasConstructor(original.second) }
}

private val FirSession.typealiasConstructorsStorage: FirTypealiasConstructorStorage by FirSession.sessionComponentAccessor()

class TypeAliasConstructorsSubstitutingScope private constructor(
    private val typeAliasSymbol: FirTypeAliasSymbol,
    private val delegatingScope: FirScope,
    private val session: FirSession,
) : FirScope() {
    companion object {
        @FirImplementationDetail
        fun initialize(
            typeAliasSymbol: FirTypeAliasSymbol,
            session: FirSession,
            scopeSession: ScopeSession,
        ): FirScope {
            val expandedType = typeAliasSymbol.resolvedExpandedTypeRef.coneType.fullyExpandedType(session)
            // A type alias to a union type has no constructors
            if (expandedType !is ConeClassLikeType) return FirTypeScope.Empty
            val expandedTypeScope = expandedType.scope(
                session, scopeSession,
                CallableCopyTypeCalculator.DoNothing,
                // Must be `STATUS`; otherwise we can't create substitution overrides for constructor symbols,
                // which we need to map typealias arguments to the expanded type arguments, which happens when
                // we request declared constructor symbols from the scope returned below.
                // See: `LLFirPreresolvedReversedDiagnosticCompilerFE10TestDataTestGenerated.testTypealiasAnnotationWithFixedTypeArgument`
                requiredMembersPhase = FirResolvePhase.STATUS,
            ) ?: return FirTypeScope.Empty

            return TypeAliasConstructorsSubstitutingScope(typeAliasSymbol, expandedTypeScope, session)
        }
    }

    private val aliasedTypeExpansionGloballyEnabled: Boolean = session
        .languageVersionSettings
        .getFlag(AnalysisFlags.expandTypeAliasesInTypeResolution)

    private val typealiasConstructorStorage = session.typealiasConstructorsStorage

    override fun processDeclaredConstructors(processor: (FirConstructorSymbol) -> Unit) {
        delegatingScope.processDeclaredConstructors { originalConstructorSymbol ->
            val typealiasConstructor = typealiasConstructorStorage.cachedConstructors.getValue(
                typeAliasSymbol to originalConstructorSymbol,
                this
            )
            processor(typealiasConstructor)
        }
    }

    fun createTypealiasConstructor(originalConstructorSymbol: FirConstructorSymbol): FirConstructorSymbol {
        val originalConstructor = originalConstructorSymbol.fir
        val newConstructorSymbol = FirConstructorSymbol(originalConstructorSymbol.callableId)

        buildConstructor {
            symbol = newConstructorSymbol

            // Typealiased constructors point to the typealias source for the convenience of Analysis API
            source = typeAliasSymbol.source
            resolvePhase = originalConstructor.resolvePhase
            // We consider typealiased constructors to be coming from the module of the typealias
            moduleData = typeAliasSymbol.moduleData
            origin = FirDeclarationOrigin.Synthetic.TypeAliasConstructor
            attributes = originalConstructor.attributes.copy()

            typeAliasSymbol.fir.typeParameters.mapTo(typeParameters) {
                buildConstructedClassTypeParameterRef { symbol = it.symbol }
            }

            status = originalConstructor.status
            isLocal = originalConstructor.isLocal

            deprecationsProvider = originalConstructor.deprecationsProvider
            containerSource = originalConstructor.containerSource

            originalConstructor.contextParameters.mapTo(contextParameters) {
                buildValueParameterCopy(it) {
                    symbol = FirValueParameterSymbol()
                    moduleData = typeAliasSymbol.moduleData
                    origin = FirDeclarationOrigin.Synthetic.TypeAliasConstructor
                    containingDeclarationSymbol = newConstructorSymbol
                }
            }

            originalConstructor.valueParameters.mapTo(valueParameters) { originalParameter ->
                buildValueParameterCopy(originalParameter) {
                    symbol = FirValueParameterSymbol()
                    moduleData = typeAliasSymbol.moduleData
                    origin = FirDeclarationOrigin.Synthetic.TypeAliasConstructor
                    containingDeclarationSymbol = newConstructorSymbol
                    // As in fake overrides, only the presence of a default value matters,
                    // so we shouldn't share the original expression which can be replaced during resolution
                    defaultValue = originalParameter.defaultValue?.let {
                        buildExpressionStub { coneTypeOrNull = originalParameter.returnTypeRef.coneTypeOrNull }
                    }
                }
            }

            returnTypeRef = originalConstructor.returnTypeRef.let {
                if (aliasedTypeExpansionGloballyEnabled) {
                    it.withReplacedConeType(it.coneType.withAbbreviation(AbbreviatedTypeAttribute(typeAliasSymbol.defaultType())))
                } else {
                    it
                }
            }

            annotations.addAll(originalConstructor.annotations)

            val outerType = (typeAliasSymbol.resolvedExpandedTypeRef.coneType as? ConeClassLikeType)?.let { expandedType ->
                outerType(expandedType, session) { session.firProvider.getContainingClass(it) }
            }
            if (outerType != null) {
                // If the matched symbol is a type alias, and the expanded type is a nested class, e.g.,
                //
                //   class Outer {
                //     inner class Inner
                //   }
                //   typealias OI = Outer.Inner
                //   fun foo() { Outer().OI() }
                //
                // the chances are that `processor` belongs to [ScopeTowerLevel] (to resolve type aliases at top-level), which treats
                // the explicit receiver (`Outer()`) as an extension receiver, whereas the constructor of the nested class may regard
                // the same explicit receiver as a dispatch receiver (hence inconsistent receiver).
                // Here, we add a copy of the nested class constructor, along with the outer type as an extension receiver, so that it
                // can be seen as if resolving:
                //
                //   fun Outer.OI(): OI = ...
                //
                //
                receiverParameter = originalConstructorSymbol.fir.returnTypeRef.withReplacedConeType(outerType).let {
                    buildReceiverParameter {
                        typeRef = it
                        symbol = FirReceiverParameterSymbol()
                        moduleData = typeAliasSymbol.moduleData
                        origin = FirDeclarationOrigin.Synthetic.TypeAliasConstructor
                        containingDeclarationSymbol = newConstructorSymbol
                    }
                }
            }

            // Never treat typealiased constructors as class members, they can be only an extension or a regular function
            dispatchReceiverType = null
        }.apply {
            @OptIn(DelicateConstructorApi::class)
            typeAliasConstructorInfo = TypeAliasConstructorInfo(
                originalConstructor,
                typeAliasSymbol,
                (delegatingScope as? FirClassSubstitutionScope)?.substitutor,
            )
        }

        return newConstructorSymbol
    }

    @DelicateScopeAPI
    override fun withReplacedSessionOrNull(newSession: FirSession, newScopeSession: ScopeSession): TypeAliasConstructorsSubstitutingScope? {
        return delegatingScope.withReplacedSessionOrNull(newSession, newScopeSession)?.let {
            TypeAliasConstructorsSubstitutingScope(typeAliasSymbol, it, session)
        }
    }
}
