/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.java.direct.resolution

import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Visibilities
import org.jetbrains.kotlin.descriptors.Visibility
import org.jetbrains.kotlin.descriptors.java.JavaVisibilities
import org.jetbrains.kotlin.fir.FirEvaluatorResult
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.declarations.FirProperty
import org.jetbrains.kotlin.fir.declarations.utils.evaluatedInitializer
import org.jetbrains.kotlin.fir.declarations.utils.hasBackingField
import org.jetbrains.kotlin.fir.declarations.utils.isConst
import org.jetbrains.kotlin.fir.declarations.utils.isLateInit
import org.jetbrains.kotlin.fir.expressions.FirExpressionEvaluator
import org.jetbrains.kotlin.fir.expressions.FirLiteralExpression
import org.jetbrains.kotlin.fir.java.findJvmNameValue
import org.jetbrains.kotlin.fir.resolve.providers.getClassDeclaredPropertySymbols
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirEnumEntrySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirFieldSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirVariableSymbol
import org.jetbrains.kotlin.fir.types.FirUserTypeRef
import org.jetbrains.kotlin.fir.types.classId
import org.jetbrains.kotlin.fir.types.coneTypeOrNull
import org.jetbrains.kotlin.java.direct.util.MemberResolutionResult
import org.jetbrains.kotlin.load.kotlin.JvmPackagePartSource
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.JvmStandardClassIds
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.util.capitalizeDecapitalize.capitalizeAsciiOnly

/**
 * Resolves an external field reference (e.g. a Kotlin `const val`) referenced from a Java field
 * initializer to its compile-time constant value. When [qualifierClassId] is null, it looks for a
 * top-level property exposed through a JVM facade class (`MainKt.FOO`); otherwise it looks for a
 * class member property and then a companion-object property. Returns `null` if no case resolves
 * to a const value. For class members, a declared non-constant property is reported as
 * [MemberResolutionResult.NonConstantField] so it still shadows outer scopes, and one that is not
 * inherited as [MemberResolutionResult.NotInheritedField]. A constant's value is evaluated only when
 * [MemberResolutionResult.Constant.value] is read.
 *
 * [qualifierClassId] is the class [classQualifier] resolves to, if any. A qualified name like
 * `p.X.Y` is classified left to right (JLS 6.5.4.2), so it may denote the nested class `p.X.Y`,
 * and it never falls back to a class `Y` of a package `p.X` once `p.X` is a class. Without a
 * class, [classQualifier] can still name a JVM facade class, which is split at its last dot.
 */
internal fun FirSession.resolveExternalFieldValue(
    classQualifier: String,
    qualifierClassId: ClassId?,
    fieldName: String,
    currentPackage: FqName,
    inheritingPackages: Set<FqName>? = null,
): MemberResolutionResult? {
    if (nullableSymbolProvider == null) return null
    val propertyName = Name.identifier(fieldName)
    if (qualifierClassId == null) {
        val lastDotIndex = classQualifier.lastIndexOf('.')
        val qualifierPackage = if (lastDotIndex == -1) currentPackage else FqName(classQualifier.substring(0, lastDotIndex))
        val qualifierClassName = classQualifier.substring(lastDotIndex + 1)
        return tryResolveAsTopLevelProperty(qualifierPackage, qualifierClassName, propertyName)
    }

    var classMember: MemberResolutionResult? = null
    for (symbol in getClassDeclaredPropertySymbols(qualifierClassId, propertyName)) {
        val fieldVisibility = symbol.jvmFieldVisibility() ?: continue
        if (!fieldVisibility.isInheritedTo(inheritingPackages, qualifierClassId.packageFqName)) {
            if (classMember == null) classMember = MemberResolutionResult.NotInheritedField
            continue
        }
        if (symbol is FirEnumEntrySymbol) return MemberResolutionResult.EnumEntry(qualifierClassId, propertyName)
        symbol.tryResolveAsConstant(this)?.let { return it }
        classMember = MemberResolutionResult.NonConstantField
    }
    val companionMember = tryResolveAsCompanionMember(qualifierClassId, propertyName, inheritingPackages)
    return companionMember.takeIf { it != MemberResolutionResult.NotInheritedField } ?: classMember ?: companionMember
}

/**
 * Checks whether a field with this visibility, declared in [declaringPackage], is a member of the
 * class the lookup goes through (JLS 8.3).
 *
 * @param inheritingPackages `null` for a direct lookup in the named class, not through inheritance, so
 *   every visibility applies; otherwise the packages of all subclasses on the inheritance path down to
 *   the named class. Private fields are never inherited, and a package-private one only if every class
 *   on that path is in its package.
 */
internal fun Visibility.isInheritedTo(inheritingPackages: Set<FqName>?, declaringPackage: FqName): Boolean {
    if (inheritingPackages == null) return true
    if (this == Visibilities.Private) return false
    return this != JavaVisibilities.PackageVisibility || inheritingPackages.all { it == declaringPackage }
}

/**
 * Visibility of the JVM field this member is compiled to, or `null` if it has none. A Kotlin property
 * without a backing field is exposed only through accessors, so it hides no inherited field. A backing
 * field is private unless the property is `const`, `@JvmField` or `lateinit`.
 */
@OptIn(SymbolInternals::class)
private fun FirVariableSymbol<*>.jvmFieldVisibility(): Visibility? {
    if (this !is FirPropertySymbol) return rawStatus.visibility
    return when {
        !fir.hasBackingField -> null
        isConst || fir.hasJvmFieldAnnotation() -> rawStatus.visibility
        isLateInit -> fir.setter?.status?.visibility ?: rawStatus.visibility
        else -> Visibilities.Private
    }
}

/**
 * Java constants can be requested before the annotations of Kotlin properties are resolved and moved
 * to the backing field, so this also checks the property itself and an unresolved annotation name.
 */
private fun FirProperty.hasJvmFieldAnnotation(): Boolean =
    (annotations + backingField?.annotations.orEmpty()).any { annotation ->
        val typeRef = annotation.annotationTypeRef
        if (typeRef is FirUserTypeRef) typeRef.qualifier.last().name == JvmStandardClassIds.Annotations.JvmField.shortClassName
        else typeRef.coneTypeOrNull?.classId == JvmStandardClassIds.Annotations.JvmField
    }

/**
 * Top-level Kotlin property compiled into the JVM facade class [qualifierClassName] (e.g. `MainKt.FOO`).
 * The facade check guards `codegen/box/javaDirect/javaConstantQualifiedByJavaClassVsKotlinTopLevelConst.kt`.
 */
private fun FirSession.tryResolveAsTopLevelProperty(
    qualifierPackage: FqName,
    qualifierClassName: String,
    propertyName: Name,
): MemberResolutionResult? {
    val provider = nullableSymbolProvider ?: return null
    for (symbol in provider.getTopLevelPropertySymbols(qualifierPackage, propertyName)) {
        if (symbol.jvmFacadeClassName() != qualifierClassName) continue
        symbol.tryResolveAsConstant(this)?.let { return it }
    }
    return null
}

/**
 * Name of the JVM facade class the property is compiled into: the declaring file's `@JvmName`
 * argument, otherwise its capitalized file name plus `Kt`. `null` if the declaring file is not reachable.
 */
@OptIn(SymbolInternals::class)
private fun FirVariableSymbol<*>.jvmFacadeClassName(): String? {
    (containerSource as? JvmPackagePartSource)?.let { source ->
        return (source.facadeClassName ?: source.className).internalName.substringAfterLast('/')
    }
    val file = fir.moduleData.session.nullableFirProvider?.getFirCallableContainerFile(this) ?: return null
    return file.findJvmNameValue() ?: (file.name.removeSuffix(".kt").capitalizeAsciiOnly() + "Kt")
}

/** Companion-object property (e.g. `Foo.BAR` where `BAR` lives in `Foo.Companion`). */
@OptIn(SymbolInternals::class)
private fun FirSession.tryResolveAsCompanionMember(
    classId: ClassId,
    propertyName: Name,
    inheritingPackages: Set<FqName>?,
): MemberResolutionResult? {
    val provider = nullableSymbolProvider ?: return null
    val classSymbol = provider.getClassLikeSymbolByClassId(classId) as? FirRegularClassSymbol
    val companionClassId = classSymbol?.companionObjectSymbol?.classId ?: return null
    var companionMember: MemberResolutionResult? = null
    for (symbol in getClassDeclaredPropertySymbols(companionClassId, propertyName)) {
        val fieldVisibility = symbol.jvmFieldVisibility() ?: continue
        // The backing field of a companion property is a static field of the outer class, except for
        // a private field in an interface, which stays in the companion class.
        if (fieldVisibility == Visibilities.Private && classSymbol.classKind == ClassKind.INTERFACE) continue
        if (!fieldVisibility.isInheritedTo(inheritingPackages, companionClassId.packageFqName)) {
            companionMember = MemberResolutionResult.NotInheritedField
            continue
        }
        symbol.tryResolveAsConstant(this)?.let { return it }
        companionMember = MemberResolutionResult.NonConstantField
    }
    return companionMember
}

/**
 * Classifies a Java field or Kotlin property symbol as a constant, or returns `null` if it is not one.
 *
 * The value is extracted on first access: for a Java field, it is the `resolvedInitializer` the Java
 * loader already evaluated; for a Kotlin `const val`, it is computed via [FirExpressionEvaluator].
 */
@OptIn(SymbolInternals::class)
private fun FirVariableSymbol<*>.tryResolveAsConstant(session: FirSession): MemberResolutionResult.Constant? = when {
    this is FirFieldSymbol && hasConstantInitializer ->
        MemberResolutionResult.Constant { (resolvedInitializer as? FirLiteralExpression)?.value }
    this is FirPropertySymbol && isConst ->
        MemberResolutionResult.Constant { extractEvaluatedConstValue(fir, session) }
    else -> null
}

/** Extracts the evaluated constant value from a `const` [FirProperty] using FIR's const evaluator. */
private fun extractEvaluatedConstValue(property: FirProperty, session: FirSession): Any? {
    (property.initializer as? FirLiteralExpression)?.let { return it.value }

    val evaluated = property.evaluatedInitializer
        ?: FirExpressionEvaluator.evaluatePropertyInitializer(property, session)

    return ((evaluated as? FirEvaluatorResult.Evaluated)?.result as? FirLiteralExpression)?.value
}
