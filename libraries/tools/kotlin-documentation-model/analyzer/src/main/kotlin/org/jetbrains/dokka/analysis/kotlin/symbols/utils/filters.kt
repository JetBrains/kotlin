/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.dokka.analysis.kotlin.symbols.utils

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.annotations.KaAnnotationValue
import org.jetbrains.kotlin.analysis.api.scopes.combinedMemberScope
import org.jetbrains.kotlin.analysis.api.scopes.staticMemberScope
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaClassLikeSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaClassSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaDeclarationSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbolOrigin
import org.jetbrains.kotlin.analysis.api.symbols.allOverriddenSymbols
import org.jetbrains.kotlin.analysis.api.symbols.containingDeclaration
import org.jetbrains.kotlin.analysis.api.symbols.directlyOverriddenSymbols
import org.jetbrains.kotlin.analysis.api.symbols.markers.KaDeclarationContainerSymbol
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.analysis.api.types.symbol
import org.jetbrains.kotlin.analysis.api.visibility.isVisibleInClass
import org.jetbrains.kotlin.documentation.KdVisibility
import org.jetbrains.kotlin.documentation.analyzer.KdAnalyzerFilters
import org.jetbrains.kotlin.documentation.analyzer.internal.filtering.FilterResult
import org.jetbrains.kotlin.documentation.analyzer.internal.filtering.FiltersMatcher
import org.jetbrains.kotlin.name.StandardClassIds

context(_: KaSession)
internal fun <T : KaType> Sequence<T>.filterTypes(
    filters: KdAnalyzerFilters,
    parentSymbol: KaDeclarationSymbol? = null,
): Sequence<T> = filter {
    val symbol = it.symbol ?: return@filter false
    if (symbol.isDeprecatedHidden) return@filter false
    if (!symbol.origin.isSource) return@filter true
    it.symbol?.passesFilters(filters, parentSymbol, isParentIncluded = false) == true
}

context(_: KaSession)
internal fun <T : KaDeclarationSymbol> Sequence<T>.filterOverridenSymbols(
    filters: KdAnalyzerFilters,
    parentSymbol: KaDeclarationSymbol? = null,
): Sequence<T> = filter { !it.origin.isSource || it.containingDeclaration?.isNotFiltered(filters, parentSymbol) == true }
    .filterSymbols(filters, parentSymbol)

context(_: KaSession)
internal fun <T : KaDeclarationSymbol> Sequence<T>.filterSymbols(
    filters: KdAnalyzerFilters,
    parentSymbol: KaDeclarationSymbol? = null,
): Sequence<T> {
    val matcher = filters.matcher

    /**
     * Class members are only included in two cases:
     * - Their parent is explicitly included
     * - The member itself is explicitly included
     *
     * So if the parent is explicitly included, then [isParentIncluded] is true, and we will definitely include this member.
     * If not, we will include this member only if it is explicitly included.
     */
    val isParentIncluded = matcher.testSymbol(parentSymbol?.nearestClassLikeDeclaration) == FilterResult.INCLUDED
    return filter { it.passesFilters(filters, parentSymbol, isParentIncluded) }
}

context(_: KaSession)
internal fun <T : KaDeclarationSymbol> T.isNotFiltered(
    filters: KdAnalyzerFilters,
    parentSymbol: KaDeclarationSymbol? = null,
): Boolean = sequenceOf(this).filterSymbols(filters, parentSymbol).any()

context(_: KaSession)
private fun KaDeclarationSymbol.isVisible(
    visibilities: Set<KdVisibility>,
    parentSymbol: KaDeclarationSymbol?,
): Boolean {
    @OptIn(KaExperimentalApi::class)
    return kdVisibility() in visibilities && when (parentSymbol) {
        // `isVisibileInClass` returns `false` by default for all private symbols,
        // even if they are declared in the same class
        containingDeclaration -> true
        is KaClassSymbol if this is KaCallableSymbol -> isVisibleInClass(parentSymbol)
        else -> true
    }
}

context(_: KaSession)
private fun KaDeclarationSymbol.passesFilters(
    filters: KdAnalyzerFilters,
    parentSymbol: KaDeclarationSymbol?,
    isParentIncluded: Boolean,
): Boolean {
    val matcher = filters.matcher
    if (!this.isVisible(filters.visibilities, parentSymbol)) return false
    if (this.isDeprecatedHidden) return false
    if (matcher.isEmpty) return true

    val result = matcher.testSymbol(this)

    if (matcher.hasExclusionFilters && result == EXCLUDED) return false
    if (!matcher.hasInclusionFilters) return true
    if (result == FilterResult.INCLUDED) return true
    // Explicitly included classlike automatically includes all its members,
    // except nested classlikes: they need to be explicitly included themselves
    if (this !is KaClassLikeSymbol && isParentIncluded) return true

    // We have to include this declaration container if any of its members are included
    return (this as? KaDeclarationContainerSymbol)?.hasIncludedDeclaration(filters) == true
}

/**
 * Returns the nearest containing classlike declaration, if any
 *
 * Needed mainly for property accessors, because their direct `parentSymbol` is a property,
 * but their inclusion/exclusion is determined by the classlike containing the property
 */
context(_: KaSession)
private val KaDeclarationSymbol?.nearestClassLikeDeclaration: KaClassLikeSymbol?
    get() = when (this) {
        is KaClassLikeSymbol -> this
        else -> this?.containingDeclaration?.nearestClassLikeDeclaration
    }

private fun FiltersMatcher.testSymbol(symbol: KaDeclarationSymbol?): FilterResult {
    if (symbol == null) return FilterResult.EXCLUDED
    val annotationNames = if (hasAnnotationFilters) symbol.annotations.mapNotNull { it.classId?.asFqNameString() } else emptyList()
    val name = when (symbol) {
        is KaClassLikeSymbol -> symbol.classId?.asFqNameString()
        // only match callables if they are top-level
        is KaCallableSymbol -> symbol.callableId?.takeIf { it.classId == null }?.asSingleFqName()?.asString()
        else -> null
    }
    return when {
        name != null -> testClass(name, annotationNames)
        else -> testClassMember(annotationNames)
    }
}

context(_: KaSession)
private fun KaDeclarationContainerSymbol.hasIncludedDeclaration(filters: KdAnalyzerFilters): Boolean {
    val scope = combinedMemberScope
    return (scope.callables + scope.constructors + staticMemberScope.classifiers)
        .filterSymbols(filters, this as? KaDeclarationSymbol)
        .any()
}

private val KaSymbolOrigin.isSource: Boolean
    get() = this == KaSymbolOrigin.SOURCE ||
            this == KaSymbolOrigin.SOURCE_MEMBER_GENERATED ||
            this == KaSymbolOrigin.JAVA_SOURCE

private val KaSymbolOrigin.isFakeOverride: Boolean
    get() = this == KaSymbolOrigin.SUBSTITUTION_OVERRIDE ||
            this == KaSymbolOrigin.INTERSECTION_OVERRIDE

/**
 * Returns the closest real declarations this callable overrides or is inherited from.
 *
 * Substitution overrides need special handling:
 * - [directlyOverriddenSymbols] follows only the first base of an underlying intersection.
 *   ```
 *   interface AB<T> : A<T>, B<T> // both declare `f(t: T)`
 *   interface Child : AB<String> // `Child.f` -> [A.f], but we need [A.f, B.f]
 *   ```
 * - [allOverriddenSymbols] also includes indirectly overridden declarations, which are removed here.
 *   ```
 *   open class Middle<T> : Root<T> // overrides `Root.f`
 *   class Child : Middle<String>   // `Child.f` -> [Middle.f, Root.f], but we need [Middle.f]
 *   ```
 */
context(_: KaSession)
private fun KaCallableSymbol.nearestOverriddenSymbols(): List<KaCallableSymbol> {
    if (origin != KaSymbolOrigin.SUBSTITUTION_OVERRIDE) return directlyOverriddenSymbols.toList()

    val overridden = allOverriddenSymbols.toList()
    if (overridden.size < 2) return overridden

    val indirectlyOverridden = overridden.flatMapTo(mutableSetOf()) { it.allOverriddenSymbols }
    return overridden.filter { it !in indirectlyOverridden }
}

context(_: KaSession)
internal fun KaCallableSymbol.preferredOverriddenSymbol(): KaCallableSymbol? =
    nearestOverriddenSymbols().firstOrNull { !it.isDeprecatedHidden }

context(_: KaSession)
private val KaDeclarationSymbol.isDeprecatedHidden: Boolean
    get() {
        if (containingDeclaration?.isDeprecatedHidden == true) return true
        if (this is KaCallableSymbol && origin.isFakeOverride) {
            val overridden = nearestOverriddenSymbols()
            if (overridden.isNotEmpty()) return overridden.all { it.isDeprecatedHidden }
        }

        val deprecatedAnnotation = annotations.firstOrNull { it.classId == StandardClassIds.Annotations.Deprecated }

        val level = deprecatedAnnotation?.arguments
            ?.firstOrNull { it.name.asString() == "level" }
            ?.expression as? KaAnnotationValue.EnumEntryValue

        return level?.callableId?.callableName?.asString() == "HIDDEN"
    }
