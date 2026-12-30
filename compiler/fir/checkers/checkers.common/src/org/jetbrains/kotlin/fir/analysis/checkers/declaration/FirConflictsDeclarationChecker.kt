/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.analysis.checkers.declaration

import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory1
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.FirNameConflictsTracker
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.FirSessionComponent
import org.jetbrains.kotlin.fir.analysis.checkers.*
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrors
import org.jetbrains.kotlin.fir.containingClassLookupTag
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.declarations.utils.getDestructuredParameter
import org.jetbrains.kotlin.fir.declarations.utils.isExpect
import org.jetbrains.kotlin.fir.isEnabled
import org.jetbrains.kotlin.fir.packageFqName
import org.jetbrains.kotlin.fir.resolve.getContainingClassSymbol
import org.jetbrains.kotlin.fir.scopes.impl.DelicateConstructorApi
import org.jetbrains.kotlin.fir.scopes.impl.FirPackageMemberScope
import org.jetbrains.kotlin.fir.scopes.impl.PACKAGE_MEMBER
import org.jetbrains.kotlin.fir.scopes.impl.isCompilerGeneratedCompanion
import org.jetbrains.kotlin.fir.scopes.impl.typeAliasConstructorInfo
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirConstructorSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.SpecialNames
import org.jetbrains.kotlin.utils.SmartSet

interface PlatformConflictDeclarationsDiagnosticDispatcher : FirSessionComponent {
    context(context: CheckerContext)
    fun getDiagnostic(
        conflictingDeclaration: FirBasedSymbol<*>,
        symbols: SmartSet<FirBasedSymbol<*>>
    ): KtDiagnosticFactory1<Collection<FirBasedSymbol<*>>>?

    object DEFAULT : PlatformConflictDeclarationsDiagnosticDispatcher {
        context(context: CheckerContext)
        override fun getDiagnostic(
            conflictingDeclaration: FirBasedSymbol<*>,
            symbols: SmartSet<FirBasedSymbol<*>>
        ): KtDiagnosticFactory1<Collection<FirBasedSymbol<*>>> {
            return when (conflictingDeclaration) {
                is FirNamedFunctionSymbol, is FirConstructorSymbol -> FirErrors.CONFLICTING_OVERLOADS
                is FirClassLikeSymbol<*> if conflictingDeclaration.isCompilerGeneratedCompanion() -> FirErrors.COMPILER_PLUGIN_REDECLARATION
                is FirClassLikeSymbol<*>
                    if conflictingDeclaration.getContainingClassSymbol() == null && symbols.any { it is FirClassLikeSymbol<*> }
                    -> FirErrors.CLASSIFIER_REDECLARATION
                else -> FirErrors.REDECLARATION
            }
        }
    }
}

val FirSession.conflictDeclarationsDiagnosticDispatcher: PlatformConflictDeclarationsDiagnosticDispatcher? by FirSession.nullableSessionComponentAccessor()

sealed class FirConflictsDeclarationChecker(kind: MppCheckerKind) : FirBasicDeclarationChecker(kind) {
    data object Regular : FirConflictsDeclarationChecker(MppCheckerKind.Platform)
    data object ForExpect : FirConflictsDeclarationChecker(MppCheckerKind.Common)

    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(declaration: FirDeclaration) {
        val isCommon = mppKind == MppCheckerKind.Common
        val isExpect = declaration is FirMemberDeclaration && declaration.isExpect
        if (isCommon != isExpect) return
        checkImpl(declaration)
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun checkImpl(declaration: FirDeclaration) {
        when (declaration) {
            is FirFile -> {
                val inspector = FirDeclarationCollector<FirBasedSymbol<*>>(context)
                checkFile(declaration, inspector)
                reportConflicts(inspector.declarationConflictingSymbols, inspector.declarationShadowedViaContextParameters, declaration)
            }
            is FirClass -> {
                if (declaration.source?.kind !is KtFakeSourceElementKind) {
                    checkForLocalRedeclarations(declaration.typeParameters)
                }
                val inspector = FirDeclarationCollector<FirBasedSymbol<*>>(context)
                inspector.collectClassMembers(declaration.symbol)
                reportConflicts(inspector.declarationConflictingSymbols, inspector.declarationShadowedViaContextParameters, declaration)
            }
            else -> {
                if (declaration.source?.kind !is KtFakeSourceElementKind && declaration is FirTypeParameterRefsOwner) {
                    if (declaration is FirFunction || declaration is FirProperty) {
                        val destructuredParameters = getDestructuredParameters(declaration)
                        checkForLocalRedeclarations(destructuredParameters)
                    }
                    checkForLocalRedeclarations(declaration.typeParameters)
                }
            }
        }
    }

    private fun getDestructuredParameters(declaration: FirCallableDeclaration): List<FirVariable> {
        return buildList {
            declaration.contextParameters.filterTo(this) { it.valueParameterKind == FirValueParameterKind.ContextParameter }

            if (declaration is FirFunction) {
                addAll(declaration.valueParameters)

                val destructuredParametersBoxes = declaration.valueParameters
                    .filter { it.name == SpecialNames.DESTRUCT }
                    .mapTo(mutableSetOf()) { it.symbol }

                declaration.body?.statements?.mapNotNullTo(this) {
                    (it as? FirVariable)?.takeIf { it.getDestructuredParameter() in destructuredParametersBoxes }
                }
            }

            if (declaration is FirProperty) {
                declaration.setter
                    ?.takeUnless { it.source?.kind is KtFakeSourceElementKind.DefaultAccessor }
                    ?.valueParameters
                    ?.let { addAll(it) }
            }
        }
    }

    context(reporter: DiagnosticReporter, context: CheckerContext)
    private fun reportConflicts(
        declarationConflictingSymbols: Map<FirBasedSymbol<*>, SmartSet<FirBasedSymbol<*>>>,
        declarationShadowedViaContextParameters: Map<FirBasedSymbol<*>, SmartSet<FirBasedSymbol<*>>>,
        container: FirDeclaration,
    ) {
        declarationConflictingSymbols.forEach { [conflictingDeclaration, symbols] ->
            if (symbols.isEmpty() || conflictingDeclaration.isInheritedUnchanged(container)) return@forEach
            val source = conflictingDeclaration.getSourceForReporting(container)
            // For every primary constructor there is a parent,
            // FirRegularClass declaration, and those clash too,
            // resulting in REDECLARATION.
            if (conflictingDeclaration.isPrimaryConstructor && symbols.all { it.isPrimaryConstructor }) return@forEach

            if (symbols.singleOrNull()?.let { isExpectAndNonExpect(conflictingDeclaration, it) } == true) {
                reporter.reportOn(source, FirErrors.EXPECT_AND_ACTUAL_IN_THE_SAME_MODULE, conflictingDeclaration)
                return@forEach
            }

            // `expect`s may clash with non-`expect`s, but we want to allow `expect`s that don't clash before actualization.
            if (
                LanguageFeature.AllowMultipleExpectsForSingleActual.isEnabled() &&
                (this == Regular) && conflictingDeclaration.isExpect() && symbols.all { it.isExpect() }
            ) {
                return@forEach
            }

            val dispatcher =
                context.session.conflictDeclarationsDiagnosticDispatcher ?: PlatformConflictDeclarationsDiagnosticDispatcher.DEFAULT
            val factory = dispatcher.getDiagnostic(conflictingDeclaration, symbols)

            if (factory != null) {
                reporter.reportOn(source, factory, symbols)
            }
        }

        declarationShadowedViaContextParameters.forEach { [conflictingDeclaration, symbols] ->
            if (symbols.isNotEmpty() && !conflictingDeclaration.isInheritedUnchanged(container)) {
                val source = conflictingDeclaration.getSourceForReporting(container)
                reporter.reportOn(source, FirErrors.CONTEXTUAL_OVERLOAD_SHADOWED, symbols)
            }
        }
    }

    /**
     * Whether [container] inherits this member as it is declared in the superclass, so its conflicts aren't caused by [container].
     *
     * Substituted and delegated members are created for the derived class, which is their containing class. They may only conflict there.
     */
    private fun FirBasedSymbol<*>.isInheritedUnchanged(container: FirDeclaration): Boolean =
        container is FirClass &&
                this is FirCallableSymbol<*> &&
                // Constructors aren't inherited, but the ones of nested classes are checked together with the members of the outer class.
                this !is FirConstructorSymbol &&
                containingClassLookupTag() != container.symbol.toLookupTag()

    @OptIn(DelicateConstructorApi::class)
    private fun FirBasedSymbol<*>.getSourceForReporting(container: FirDeclaration): KtSourceElement? = when {
        this !is FirCallableSymbol<*> -> source
        origin == FirDeclarationOrigin.Source -> source
        origin == FirDeclarationOrigin.Synthetic.TypeAliasConstructor ->
            (this as? FirConstructorSymbol)?.typeAliasConstructorInfo?.typeAliasSymbol?.source
        // Generated constructors may belong to a class nested in the container, see `isInheritedUnchanged`.
        this is FirConstructorSymbol -> getContainingClassSymbol()?.source ?: container.source
        else -> container.source
    }

    private fun isExpectAndNonExpect(first: FirBasedSymbol<*>, second: FirBasedSymbol<*>): Boolean {
        val firstIsExpect = first.resolvedStatus?.isExpect == true
        val secondIsExpect = second.resolvedStatus?.isExpect == true
        /*
         * this `xor` is equivalent to the following check:
         * when {
         *    !firstIsExpect && secondIsExpect -> true
         *    firstIsExpect && !secondIsExpect -> true
         *    else -> false
         * }
         */

        return firstIsExpect xor secondIsExpect
    }

    private val FirBasedSymbol<*>.isPrimaryConstructor: Boolean
        get() = this is FirConstructorSymbol && isPrimary || origin == FirDeclarationOrigin.Synthetic.TypeAliasConstructor

    context(context: CheckerContext)
    private fun checkFile(file: FirFile, inspector: FirDeclarationCollector<FirBasedSymbol<*>>) {
        val packageMemberScope: FirPackageMemberScope =
            context.sessionHolder.scopeSession.getOrBuild(file.packageFqName to context.session, PACKAGE_MEMBER) {
                FirPackageMemberScope(file.packageFqName, context.sessionHolder.session)
            }
        inspector.collectTopLevel(file, packageMemberScope)
    }
}

class FirNameConflictsTrackerImpl : FirNameConflictsTracker() {
    data class ClassifierRedeclarationImpl(
        override val classifierSymbol: FirClassLikeSymbol<*>,
        override val containingFile: FirFile?,
    ) : ClassifierRedeclaration()

    private val redeclaredClassifiers: MutableMap<ClassId, Set<ClassifierRedeclarationImpl>> = HashMap()

    override fun getClassifierRedeclarations(classId: ClassId): Collection<ClassifierRedeclaration> =
        redeclaredClassifiers[classId].orEmpty()

    override fun registerClassifierRedeclaration(
        classId: ClassId,
        newSymbol: FirClassLikeSymbol<*>,
        newSymbolFile: FirFile,
        prevSymbol: FirClassLikeSymbol<*>,
        prevSymbolFile: FirFile?,
    ) {
        redeclaredClassifiers.merge(
            classId,
            linkedSetOf(
                ClassifierRedeclarationImpl(newSymbol, newSymbolFile),
                ClassifierRedeclarationImpl(prevSymbol, prevSymbolFile),
            ),
        ) { a, b -> a + b }
    }
}
