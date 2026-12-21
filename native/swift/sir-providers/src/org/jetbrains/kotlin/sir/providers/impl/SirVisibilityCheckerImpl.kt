/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.sir.providers.impl

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.export.utilities.isAllSuperTypesExported
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.analysis.api.symbols.markers.KaAnnotatedSymbol
import org.jetbrains.kotlin.analysis.api.types.*
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.sir.SirAvailability
import org.jetbrains.kotlin.sir.SirTypeVariance
import org.jetbrains.kotlin.sir.SirVisibility
import org.jetbrains.kotlin.sir.providers.SirSession
import org.jetbrains.kotlin.sir.providers.SirTypeProvider
import org.jetbrains.kotlin.sir.providers.SirVisibilityChecker
import org.jetbrains.kotlin.sir.providers.sirModule
import org.jetbrains.kotlin.sir.providers.typeParametersKeptInSwift
import org.jetbrains.kotlin.sir.providers.utils.*
import org.jetbrains.kotlin.sir.providers.withSessions
import org.jetbrains.kotlin.sir.util.SirPlatformModule
import org.jetbrains.kotlin.types.Variance
import org.jetbrains.kotlin.utils.addIfNotNull
import org.jetbrains.kotlin.utils.findIsInstanceAnd
import org.jetbrains.kotlin.utils.zipIfSizesAreEqual

public class SirVisibilityCheckerImpl(
    private val sirSession: SirSession,
    private val unsupportedDeclarationReporter: UnsupportedDeclarationReporter,
    private val enableCoroutinesSupport: Boolean,
    private val hiddenModules: List<KaModule>
) : SirVisibilityChecker {
    override fun KaDeclarationSymbol.sirAvailability(): SirAvailability = sirSession.withSessions {
        val ktSymbol = this@sirAvailability

        if (ktSymbol is KaClassSymbol && ktSymbol.classId?.let { sirSession.isClassIdSupported(it) } == true) {
            return@withSessions SirAvailability.Available(SirVisibility.PUBLIC)
        }

        val visibility = object {
            var value: SirVisibility = SirVisibility.entries.last()
                set(newValue) {
                    field = minOf(field, newValue)
                }
        }

        if (hiddenModules.contains(ktSymbol.containingModule)) {
            return@withSessions SirAvailability.Hidden("Declaration comes from a module excluded from Swift Export")
        }

        val containingModule = ktSymbol.containingModule.sirModule()
        if (containingModule is SirPlatformModule) {
            // The majority of platform libraries can be mapped onto Xcode SDK modules. However, there are exceptions to this rule.
            // This means that `import $platformLibraryName` would be invalid in Swift. For the sake of simplicity, we skip such declarations.
            if (setOf("posix", "darwin", "zlib", "objc", "builtin", "CFCGTypes").contains(containingModule.name)) {
                return@withSessions SirAvailability.Unavailable("Types from certain platform libraries are hidden")
            } else {
                if (ktSymbol is KaTypeAliasSymbol)
                    return@withSessions SirAvailability.Hidden("Typealiases from platform libs are sometimes point to custom-exported objc types which we can not detect")
                else
                    visibility.value = SirVisibility.PUBLIC
            }
        }
        // We care only about public API.
        if (!ktSymbol.visibility.isExposedToSwift) {
            visibility.value = SirVisibility.PRIVATE
        }
        // Hidden declarations are, well, hidden.
        val deprecatedAnnotation = ktSymbol.deprecatedAnnotation
        if (deprecatedAnnotation?.level == DeprecationLevel.HIDDEN) {
            visibility.value = SirVisibility.PRIVATE
        }
        if (deprecatedAnnotation?.level == DeprecationLevel.ERROR && (ktSymbol.containingDeclaration as? KaNamedClassSymbol)?.classKind == KaClassKind.INTERFACE) {
            return@withSessions SirAvailability.Unavailable("Protocol members with DeprecationLevel.ERROR are unsupported")
        }
        if (ktSymbol is KaCallableSymbol && ktSymbol.dependsOnTypeArgumentsErasedInSwift()) {
            return@withSessions SirAvailability.Unavailable("Callables that depend on type arguments erased in Swift are not supported yet")
        }
        if (ktSymbol is KaCallableSymbol && ktSymbol.typeParameters.hasUnsupportedFBoundedTypeParameters()) {
            return@withSessions SirAvailability.Unavailable("Callables with F-bounded generics are not supported yet")
        }
        if (containsHidesFromObjCAnnotation(ktSymbol)) {
            return@withSessions SirAvailability.Unavailable("Declaration is @HiddenFromObjC")
        }
        if (ktSymbol is KaNamedFunctionSymbol && ktSymbol.overridesKotlinAnyMember()) {
            // `toString`, `hashCode` and `equals` pre provided as `description`, `hash`, and `isEqual` by KotlinBase.
            return@withSessions SirAvailability.Unavailable("kotlin.Any members are exposed as through KotlinBase")
        }
        when (val parentAvailability = (ktSymbol.containingSymbol as? KaDeclarationSymbol?)?.sirAvailability()) {
            is SirAvailability.Unavailable -> return@withSessions SirAvailability.Unavailable("Declaration's lexical parent is unavailable")
            is SirAvailability.Available -> visibility.value = parentAvailability.visibility
            is SirAvailability.Hidden, null -> {}
        }
        if (ktSymbol.hasNonPublicOptIns) {
            return@withSessions SirAvailability.Unavailable("Declarations with non-public OptIn requirements are unsupported")
        }
        visibility.value = when (ktSymbol) {
            is KaNamedClassSymbol -> {
                val exported = ktSymbol.isExported()
                if (exported is SirAvailability.Available) {
                    exported.visibility
                } else return@withSessions exported
            }
            is KaConstructorSymbol -> {
                SirVisibility.PUBLIC
            }
            is KaNamedFunctionSymbol -> {
                if (!ktSymbol.isExported()) {
                    return@withSessions SirAvailability.Hidden("Function declaration kind isn't supported yet")
                } else {
                    SirVisibility.PUBLIC
                }
            }
            is KaVariableSymbol -> {
                val exported = ktSymbol.isExported()
                if (exported is SirAvailability.Available) {
                    exported.visibility
                } else return@withSessions exported
            }
            is KaPropertySetterSymbol -> SirVisibility.PUBLIC
            is KaTypeAliasSymbol -> ktSymbol.expandedType.fullyExpandedType.let { type ->
                if (type is KaFunctionType) {
                    var visibility = SirVisibility.PUBLIC
                    for (type in type.allParameterTypes + type.returnType) {
                        when (val availability = type.availability()) {
                            is SirAvailability.Available -> visibility = minOf(visibility, availability.visibility)
                            is SirAvailability.Hidden -> return@withSessions SirAvailability.Hidden("Type in functional typealias is hidden")
                            is SirAvailability.Unavailable -> return@withSessions SirAvailability.Unavailable("Type in functional typealias is unavailable")
                        }
                    }
                    visibility
                } else if (type.classId in KaStandardTypeClassIds.PRIMITIVES || type.classId == KaStandardTypeClassIds.NOTHING) {
                    SirVisibility.PUBLIC
                } else when (val availability = type.availability()) {
                    is SirAvailability.Available -> availability.visibility
                    is SirAvailability.Hidden -> return@withSessions SirAvailability.Hidden("Typealias target is hidden")
                    is SirAvailability.Unavailable -> return@withSessions SirAvailability.Unavailable("Typealias target is unavailable")
                }
            }
            else -> return@withSessions SirAvailability.Unavailable("Declaration kind isn't supported yet")
        }

        return@withSessions SirAvailability.Available(visibility.value)
    }

    private fun KaNamedFunctionSymbol.isExported(): Boolean = sirSession.withSessions {
        // TODO(KT-87720): Support companion blocks and extensions.
        @OptIn(KaExperimentalApi::class)
        if (isCompanion && !isValueOfOnEnum(this@isExported)) {
            unsupportedDeclarationReporter.report(this@isExported, "companion blocks and extensions are not supported yet.")
            return@withSessions false
        }
        if (origin !in SUPPORTED_SYMBOL_ORIGINS) {
            unsupportedDeclarationReporter.report(this@isExported, "${origin.name.lowercase()} origin is not supported yet.")
            return@withSessions false
        }
        if (isSuspend && !enableCoroutinesSupport) {
            unsupportedDeclarationReporter.report(this@isExported, "suspend functions are not supported yet.")
            return@withSessions false
        }
        if (isInline && typeParameters.any { it.isReified }) {
            unsupportedDeclarationReporter.report(this@isExported, "inline functions with reified type parameters are not supported yet.")
            return@withSessions false
        }
        return@withSessions true
    }

    private fun KaNamedFunctionSymbol.overridesKotlinAnyMember(): Boolean = sirSession.withSessions {
        allOverriddenSymbols.any { (it.containingDeclaration as? KaClassSymbol)?.classId == KaStandardTypeClassIds.ANY }
    }

    private fun KaNamedClassSymbol.isExported(): SirAvailability = sirSession.withSessions {

        if (hasHiddenAncestors()) {
            return@withSessions SirAvailability.Unavailable("Has hidden ancestors")
        }

        if (!isAllContainingSymbolsExported()) {
            return@withSessions SirAvailability.Hidden("Some containing symbol is hidden")
        }

        if (isFromTemporarilyIgnoredPackage()) {
            return@withSessions SirAvailability.Unavailable("From ignored package")
        }

        if (typeParameters.any { it.upperBounds.size > 1 }) {
            return@withSessions SirAvailability.Unavailable("Classes with multiple generic upper bounds are not supported yet")
        }

        // Any is exported as a KotlinBase class.
        if (classId == KaStandardTypeClassIds.ANY) {
            return@withSessions SirAvailability.Unavailable("ClassId = Any")
        }
        if (classKind == KaClassKind.ANNOTATION_CLASS || classKind == KaClassKind.ANONYMOUS_OBJECT) {
            return@withSessions SirAvailability.Unavailable("Annotation or Anonymous")
        }
        if (isKotlinObjCClass()) {
            unsupportedDeclarationReporter.report(this@isExported, "Kotlin subclasses of Objective-C classes are not supported.")
            return@withSessions SirAvailability.Unavailable("Kotlin subclass of an Objective-C class")
        }
        if (classKind == KaClassKind.ENUM_CLASS) {
            if (superTypes.any { it.symbol?.classId?.asSingleFqName() == FqName("kotlinx.cinterop.CEnum") }) {
                unsupportedDeclarationReporter.report(this@isExported, "C enums are not supported yet.")
                return@withSessions SirAvailability.Unavailable("C enums")
            }
            return@withSessions SirAvailability.Available(SirVisibility.PUBLIC)
        }

        if (!(isAllSuperTypesExported { this.isExported() is SirAvailability.Available })) {
            return@withSessions SirAvailability.Hidden("Some super type isn't available")
        }

        return@withSessions SirAvailability.Available(SirVisibility.PUBLIC)
    }

    private fun KaVariableSymbol.isExported(): SirAvailability = sirSession.withSessions {
        if (hasHiddenGetter) {
            return@withSessions SirAvailability.Hidden("Property declaration has hidden accessors")
        }
        // TODO(KT-87720): Support companion blocks and extensions.
        @OptIn(KaExperimentalApi::class)
        if (isCompanion && this !is KaEnumEntrySymbol) {
            return@withSessions SirAvailability.Hidden("companion blocks and extensions are not supported yet.")
        }
        return@withSessions SirAvailability.Available(SirVisibility.PUBLIC)
    }

    private fun KaType.availability(): SirAvailability = sirSession.withSessions {
        (expandedSymbol as? KaDeclarationSymbol)?.sirAvailability()
            ?: SirAvailability.Unavailable("Type is not a declaration")
    }

    private val KaVariableSymbol.hasHiddenGetter
        get() = (this as? KaPropertySymbol)?.getter?.deprecatedAnnotation?.level == DeprecationLevel.HIDDEN

    private fun KaClassSymbol.hasHiddenAncestors(): Boolean = sirSession.withSessions {
        generateSequence(this@hasHiddenAncestors) { symbol ->
            symbol.superTypes.map { it.symbol }.findIsInstanceAnd<KaClassSymbol> { it.classKind != KaClassKind.INTERFACE }
        }.drop(1).any { symbol ->
            symbol.deprecatedAnnotation?.level.let { it == DeprecationLevel.HIDDEN }
        }
    }

    context(ka: KaSession)
    private fun isValueOfOnEnum(function: KaNamedFunctionSymbol): Boolean {
        with(function) {
            val parent = containingSymbol as? KaClassSymbol ?: return false
            return isStatic && name == StandardNames.ENUM_VALUE_OF && parent.classKind == KaClassKind.ENUM_CLASS
        }
    }

    private fun KaNamedClassSymbol.isKotlinObjCClass(): Boolean = sirSession.withSessions {
        val externalObjCClassClassId = ClassId.fromString("kotlinx/cinterop/ExternalObjCClass")
        val objCObjectClassId = ClassId.fromString("kotlinx/cinterop/ObjCObject")

        if (origin == KaSymbolOrigin.NATIVE_FORWARD_DECLARATION) return@withSessions false
        if (classId?.packageFqName == objCObjectClassId.packageFqName) return@withSessions false

        val isImportedFromObjC = generateSequence<KaClassSymbol>(this@isKotlinObjCClass) { it.containingSymbol as? KaClassSymbol }
            .any { externalObjCClassClassId in it.annotations }

        !isImportedFromObjC && defaultType.allSupertypes.any { it.symbol?.classId == objCObjectClassId }
    }

    private fun KaNamedClassSymbol.isAllContainingSymbolsExported(): Boolean = sirSession.withSessions {
        if (containingSymbol !is KaNamedClassSymbol) return@withSessions true
        return@withSessions (containingSymbol as? KaNamedClassSymbol)?.isExported() is SirAvailability.Available
    }
}

private val KaSymbolVisibility.isExposedToSwift: Boolean
    get() = when (this) {
        KaSymbolVisibility.PUBLIC, KaSymbolVisibility.PACKAGE_PROTECTED -> true
        else -> false
    }

context(ka: KaSession)
private fun containsHidesFromObjCAnnotation(symbol: KaAnnotatedSymbol): Boolean {
    return symbol.annotations.any { annotation ->
        val annotationClassId = annotation.classId ?: return@any false
        val annotationClassSymbol = findClass(annotationClassId) ?: return@any false
        ClassId.topLevel(FqName("kotlin.native.HidesFromObjC")) in annotationClassSymbol.annotations
    }
}


private val SUPPORTED_SYMBOL_ORIGINS = setOf(KaSymbolOrigin.SOURCE, KaSymbolOrigin.LIBRARY)

/**
 * Checks whether Swift can pass this callable a value whose type arguments Kotlin can't prove, because Swift doesn't see them:
 * ```kotlin
 * class Box<T>(val t: T)
 * fun takeBox(box: Box<String>)    // Swift: func takeBox(box: Box), which accepts any Box: unavailable
 * fun takeAnyBox(box: Box<Any?>)   // fine
 * fun returnBox(): Box<String>     // fine: the value goes from Kotlin to Swift
 * ```
 */
context(ka: KaSession, sirSession: SirSession)
private fun KaCallableSymbol.dependsOnTypeArgumentsErasedInSwift(): Boolean {
    val parameterPosition = if (isOverridableInSwift) SirTypeVariance.INVARIANT else SirTypeVariance.CONTRAVARIANT
    return allParameters.any { it.returnType.dependsOnTypeArgumentsErasedInSwift(parameterPosition) } ||
            // Known gap: the result of a Swift override goes from Swift to Kotlin, see [isOverridableInSwift].
            returnType.dependsOnTypeArgumentsErasedInSwift(SirTypeVariance.COVARIANT)
}

/**
 * Checks whether Swift can override this member: Swift classes can implement exported interfaces and subclass open classes,
 * and Kotlin calls such overrides through reverse bridges (see `needsReverseBridge` in sir-light-classes).
 *
 * Kotlin passes its own arguments to a Swift override, so the parameters are checked in both directions:
 * ```kotlin
 * fun register(callback: (Box<String>) -> Unit)      // fine: only Kotlin calls `callback`
 *
 * interface Registry {
 *     fun register(callback: (Box<String>) -> Unit)  // unavailable: a Swift override can call `callback` with any Box
 * }
 * ```
 * The result of a Swift override isn't checked, so that such members stay available for Kotlin implementations.
 * This is a known gap:
 * ```kotlin
 * interface Source {
 *     fun box(): Box<String>  // available, but a Swift override can return any Box
 * }
 * ```
 */
context(ka: KaSession)
private val KaCallableSymbol.isOverridableInSwift: Boolean
    get() {
        if (modality == KaSymbolModality.FINAL) return false
        val owner = containingDeclaration as? KaNamedClassSymbol ?: return false
        return when (owner.classKind) {
            KaClassKind.INTERFACE -> true
            KaClassKind.CLASS -> owner.modality != KaSymbolModality.FINAL
            else -> false
        }
    }

/**
 * Checks whether a value of this type, crossing the Swift–Kotlin boundary at [position],
 * can come from Swift with type arguments that Kotlin can't prove.
 *
 * Swift erases the type arguments of most generic types, see [SirTypeProvider.typeParametersKeptInSwift],
 * so a value from Swift can only be restored with the bounds of its type parameters, see [isNarrowerThanBoundOf]:
 * ```kotlin
 * fun takeBox(box: Box<String>)  // bridge: dereferenceExternalRCRef(box) as Box<kotlin.Any?>
 * ```
 * Only values coming from Swift matter, so nothing in [SirTypeVariance.COVARIANT] position is checked,
 * except for the parameters of function types, which go in the opposite direction:
 * ```kotlin
 * fun takeCallback(callback: (Box<String>) -> Unit)  // fine: Kotlin calls `callback` with its own Box<String>
 * fun returnCallback(): (Box<String>) -> Unit        // unavailable: Swift calls the result with any Box
 * ```
 */
context(ka: KaSession, sirSession: SirSession)
private fun KaType.dependsOnTypeArgumentsErasedInSwift(position: SirTypeVariance): Boolean {
    val type = resolveUpperBound()
    type.abbreviation?.let { abbreviation ->
        val typeAlias = abbreviation.symbol as? KaTypeAliasSymbol
        if (typeAlias != null) return typeAlias.dependsOnTypeArgumentsErasedInSwift(abbreviation.typeArguments, position)
    }
    val classType = type.fullyExpandedType as? KaClassType ?: return false
    return when {
        classType is KaFunctionType ->
            classType.allParameterTypes.any { it.dependsOnTypeArgumentsErasedInSwift(position.flip()) } ||
                    classType.returnType.dependsOnTypeArgumentsErasedInSwift(position)
        else -> classType.typeArgumentsDependOnErasure(position)
    }
}

/**
 * Swift sees a typealias usage as the Swift typealias, which is declared once, with the type parameters replaced by their bounds.
 * So the use-site [typeArguments] are erased, even if the expanded type keeps them:
 * ```kotlin
 * typealias ListAlias<T> = List<T>            // Swift: typealias ListAlias = [(any _KotlinBridgeable)?]
 * fun takeListAlias(list: ListAlias<String>)  // unavailable: Swift passes any list
 * fun returnListAlias(): ListAlias<String>    // fine
 * ```
 */
context(ka: KaSession, sirSession: SirSession)
private fun KaTypeAliasSymbol.dependsOnTypeArgumentsErasedInSwift(
    typeArguments: List<KaTypeProjection>,
    position: SirTypeVariance,
): Boolean {
    // The Swift typealias itself, where the type parameters stand for their bounds.
    if (expandedType.dependsOnTypeArgumentsErasedInSwift(position)) return true
    // The use-site arguments, which only matter if they are narrower than their bounds and occur where values come from Swift.
    val narrowedParameters = typeParameters.zipIfSizesAreEqual(typeArguments).orEmpty()
        .filter { [parameter, argument] -> argument.isNarrowerThanBoundOf(parameter) }
        .mapTo(mutableSetOf()) { it.first }
    return narrowedParameters.isNotEmpty() && expandedType.mentionsWhereValuesComeFromSwift(narrowedParameters, position)
}

/**
 * Checks the type arguments of this class type. An argument that Swift keeps is checked like any other type,
 * see [SirTypeProvider.typeParametersKeptInSwift]. An erased argument only matters where values come from Swift,
 * and only if it's narrower than its bound:
 * ```kotlin
 * fun take(list: List<Box<String>>)  // unavailable: Swift keeps the element, but the Box inside is erased
 * fun take(box: Box<String>)         // unavailable: Swift erases the argument of Box
 * fun take(box: Box<Any?>)           // fine
 * ```
 * The variance of the type parameter doesn't matter. An erased value from Swift is a `Comparable<X>` for an unknown `X`,
 * not a `Comparable<Any?>`, so even a consumer can't be proven to accept a narrower type:
 * ```kotlin
 * class Version : Comparable<Version>
 * fun takeComparable(c: Comparable<String>) = c.compareTo("x")
 * // Swift: takeComparable(c: Version()) would call `Version.compareTo` with a String
 * ```
 */
context(ka: KaSession, sirSession: SirSession)
private fun KaClassType.typeArgumentsDependOnErasure(position: SirTypeVariance): Boolean {
    val keptTypeParameters = typeParametersKeptInSwift()
    return symbol.typeParameters.zipIfSizesAreEqual(typeArguments).orEmpty().any { [parameter, argument] ->
        when (parameter) {
            in keptTypeParameters -> argument.type?.dependsOnTypeArgumentsErasedInSwift(position) == true
            else -> position != SirTypeVariance.COVARIANT && argument.isNarrowerThanBoundOf(parameter)
        }
    }
}

/**
 * Checks whether this argument is narrower than the bound of [parameter], which is all that an erased value can be restored as:
 * ```kotlin
 * class Box<T>
 * Box<Any?>    // not narrower
 * Box<*>       // not narrower: a star projection accepts any value
 * Box<String>  // narrower
 * ```
 */
context(ka: KaSession)
private fun KaTypeProjection.isNarrowerThanBoundOf(parameter: KaTypeParameterSymbol): Boolean {
    val argumentType = type ?: return false
    return !argumentType.resolveUpperBound().semanticallyEquals(parameter.resolveUpperBound())
}

/**
 * Checks whether any of [parameters] occurs in this type where values come from Swift,
 * flipping [position] for function type parameters like [dependsOnTypeArgumentsErasedInSwift] does.
 */
private fun KaType.mentionsWhereValuesComeFromSwift(parameters: Set<KaTypeParameterSymbol>, position: SirTypeVariance): Boolean =
    when (this) {
        is KaTypeParameterType -> position != SirTypeVariance.COVARIANT && symbol in parameters
        is KaFunctionType ->
            allParameterTypes.any { it.mentionsWhereValuesComeFromSwift(parameters, position.flip()) } ||
                    returnType.mentionsWhereValuesComeFromSwift(parameters, position)
        is KaClassType -> typeArguments.any { it.type?.mentionsWhereValuesComeFromSwift(parameters, position) == true }
        else -> false
    }

private val KaFunctionType.allParameterTypes: List<KaType>
    get() = contextParameterTypes + listOfNotNull(receiverType) + parameterTypes

private val KaCallableSymbol.allParameters: List<KaParameterSymbol>
    get() = buildList {
        addAll(contextParameters)
        addIfNotNull(receiverParameter)
        if (this@allParameters is KaFunctionSymbol) {
            addAll(valueParameters)
        }
    }

context(ka: KaSession)
private fun isClone(symbol: KaNamedFunctionSymbol): Boolean = with(ka) { isClone(symbol) }

context(ka: KaSession)
private fun List<KaTypeParameterSymbol>.hasUnsupportedFBoundedTypeParameters(): Boolean = any {
    it.resolveUpperBound().isUnsupportedFBoundedTypeParameter(it)
}

context(ka: KaSession)
private fun KaType?.isUnsupportedFBoundedTypeParameter(typeParameterSymbol: KaTypeParameterSymbol): Boolean {
    return when (this) {
        null -> false
        is KaTypeParameterType -> symbol == typeParameterSymbol
        is KaClassType -> symbol.typeParameters.zip(typeArguments).any { [param, arg] ->
            if (!arg.type.isUnsupportedFBoundedTypeParameter(typeParameterSymbol)) return@any false
            // Fallback to the upper bound if this is an in variance parameter
            if (param.variance != Variance.IN_VARIANCE) return@any true
            param.resolveUpperBound().isUnsupportedFBoundedTypeParameter(typeParameterSymbol)
        }
        else -> false
    }
}
