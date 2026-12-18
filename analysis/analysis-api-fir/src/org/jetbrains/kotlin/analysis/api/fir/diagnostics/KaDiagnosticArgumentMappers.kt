/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(KaUnstableDiagnosticApi::class)

package org.jetbrains.kotlin.analysis.api.fir.diagnostics

import org.jetbrains.kotlin.analysis.api.annotations.KaAnnotationTarget
import org.jetbrains.kotlin.analysis.api.fir.KaSymbolByFirBuilder
import org.jetbrains.kotlin.analysis.api.fir.symbols.toKtClassKind
import org.jetbrains.kotlin.analysis.api.fir.toKaAnnotation
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.symbols.KaClassKind
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbolVisibility
import org.jetbrains.kotlin.analysis.low.level.api.fir.projectStructure.LLFirModuleData
import org.jetbrains.kotlin.config.MavenComparableVersion
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.EffectiveVisibility
import org.jetbrains.kotlin.descriptors.RelationToType
import org.jetbrains.kotlin.descriptors.annotations.KotlinTarget
import org.jetbrains.kotlin.fir.FirModuleData
import org.jetbrains.kotlin.fir.expressions.FirAnnotation
import org.jetbrains.kotlin.metadata.deserialization.VersionRequirement
import org.jetbrains.kotlin.resolve.ForbiddenNamedArgumentsTarget
import org.jetbrains.kotlin.resolve.multiplatform.ExpectActualAnnotationsIncompatibilityType
import org.jetbrains.kotlin.resolve.multiplatform.ExpectActualMatchingCompatibility
import org.jetbrains.kotlin.serialization.deserialization.IncompatibleVersionErrorData

/**
 * Converts the effective visibility to the closest [KaSymbolVisibility].
 *
 * It works mostly the same as [EffectiveVisibility.toVisibility] does, but this implementation returns [KaSymbolVisibility.PACKAGE_PRIVATE]
 * for [EffectiveVisibility.PackagePrivate].
 */
internal fun EffectiveVisibility.toKaSymbolVisibility(): KaSymbolVisibility = when (this) {
    EffectiveVisibility.Public -> KaSymbolVisibility.PUBLIC
    is EffectiveVisibility.Protected, EffectiveVisibility.ProtectedBound -> KaSymbolVisibility.PROTECTED
    EffectiveVisibility.Internal -> KaSymbolVisibility.INTERNAL
    EffectiveVisibility.PackagePrivate -> KaSymbolVisibility.PACKAGE_PRIVATE
    is EffectiveVisibility.InternalProtected, EffectiveVisibility.InternalProtectedBound -> KaSymbolVisibility.PRIVATE
    EffectiveVisibility.PrivateInFile, EffectiveVisibility.PrivateInClass -> KaSymbolVisibility.PRIVATE
    EffectiveVisibility.Local -> KaSymbolVisibility.LOCAL
    EffectiveVisibility.Unknown -> KaSymbolVisibility.UNKNOWN
}

internal fun RelationToType.toKaRelationToType(): KaRelationToType = when (this) {
    RelationToType.CONSTRUCTOR -> KaRelationToType.CONSTRUCTOR
    RelationToType.CONTAINER -> KaRelationToType.CONTAINER
    RelationToType.ARGUMENT -> KaRelationToType.ARGUMENT
    RelationToType.ARGUMENT_CONTAINER -> KaRelationToType.ARGUMENT_CONTAINER
}

internal fun ClassKind.toKaClassKind(): KaClassKind = when (this) {
    // An enum entry with a body is an anonymous object for the Analysis API
    ClassKind.ENUM_ENTRY -> KaClassKind.ANONYMOUS_OBJECT
    else -> toKtClassKind(isCompanionObject = false)
}

/**
 * Converts the target to the closest [KaAnnotationTarget], or to `null` if there is none.
 *
 * [KotlinTarget] is more fine-grained than [KaAnnotationTarget], so the result may cover more than the original target does.
 */
internal fun KotlinTarget.toClosestKaAnnotationTarget(): KaAnnotationTarget? = when (this) {
    KotlinTarget.CLASS,
    KotlinTarget.CLASS_ONLY,
    KotlinTarget.OBJECT,
    KotlinTarget.STANDALONE_OBJECT,
    KotlinTarget.COMPANION_OBJECT,
    KotlinTarget.INTERFACE,
    KotlinTarget.ENUM_CLASS,
    KotlinTarget.LOCAL_CLASS,
    KotlinTarget.OBJECT_LITERAL,
        -> KaAnnotationTarget.CLASS

    KotlinTarget.ANNOTATION_CLASS -> KaAnnotationTarget.ANNOTATION_CLASS
    KotlinTarget.TYPE_PARAMETER -> KaAnnotationTarget.TYPE_PARAMETER

    KotlinTarget.PROPERTY,
    KotlinTarget.MEMBER_PROPERTY,
    KotlinTarget.COMPANION_MEMBER_PROPERTY,
    KotlinTarget.MEMBER_PROPERTY_WITH_BACKING_FIELD,
    KotlinTarget.MEMBER_PROPERTY_WITH_DELEGATE,
    KotlinTarget.MEMBER_PROPERTY_WITHOUT_FIELD_OR_DELEGATE,
    KotlinTarget.COMPANION_MEMBER_PROPERTY_WITH_BACKING_FIELD,
    KotlinTarget.COMPANION_MEMBER_PROPERTY_WITH_DELEGATE,
    KotlinTarget.COMPANION_MEMBER_PROPERTY_WITHOUT_FIELD_OR_DELEGATE,
    KotlinTarget.TOP_LEVEL_PROPERTY,
    KotlinTarget.COMPANION_EXTENSION_PROPERTY,
    KotlinTarget.TOP_LEVEL_PROPERTY_WITH_BACKING_FIELD,
    KotlinTarget.TOP_LEVEL_PROPERTY_WITH_DELEGATE,
    KotlinTarget.TOP_LEVEL_PROPERTY_WITHOUT_FIELD_OR_DELEGATE,
    KotlinTarget.COMPANION_EXTENSION_PROPERTY_WITH_BACKING_FIELD,
    KotlinTarget.COMPANION_EXTENSION_PROPERTY_WITH_DELEGATE,
    KotlinTarget.COMPANION_EXTENSION_PROPERTY_WITHOUT_FIELD_OR_DELEGATE,
    KotlinTarget.PROPERTY_PARAMETER,
    KotlinTarget.ENUM_ENTRY,
        -> KaAnnotationTarget.PROPERTY

    KotlinTarget.FIELD, KotlinTarget.BACKING_FIELD -> KaAnnotationTarget.FIELD
    KotlinTarget.LOCAL_VARIABLE -> KaAnnotationTarget.LOCAL_VARIABLE
    KotlinTarget.VALUE_PARAMETER -> KaAnnotationTarget.VALUE_PARAMETER
    KotlinTarget.CONSTRUCTOR -> KaAnnotationTarget.CONSTRUCTOR

    // A function literal is also an 'EXPRESSION'. Being a function is what tells it from other expressions
    KotlinTarget.FUNCTION,
    KotlinTarget.LOCAL_FUNCTION,
    KotlinTarget.MEMBER_FUNCTION,
    KotlinTarget.COMPANION_MEMBER_FUNCTION,
    KotlinTarget.TOP_LEVEL_FUNCTION,
    KotlinTarget.COMPANION_EXTENSION_FUNCTION,
    KotlinTarget.ANONYMOUS_FUNCTION,
        -> KaAnnotationTarget.FUNCTION

    KotlinTarget.PROPERTY_GETTER -> KaAnnotationTarget.PROPERTY_GETTER
    KotlinTarget.PROPERTY_SETTER -> KaAnnotationTarget.PROPERTY_SETTER
    KotlinTarget.TYPE -> KaAnnotationTarget.TYPE

    KotlinTarget.EXPRESSION, KotlinTarget.LAMBDA_EXPRESSION -> KaAnnotationTarget.EXPRESSION

    KotlinTarget.FILE -> KaAnnotationTarget.FILE
    KotlinTarget.TYPEALIAS -> KaAnnotationTarget.TYPEALIAS

    KotlinTarget.TYPE_PROJECTION,
    KotlinTarget.STAR_PROJECTION,
    KotlinTarget.INITIALIZER,
    KotlinTarget.DESTRUCTURING_DECLARATION,
        -> null
}

internal fun ForbiddenNamedArgumentsTarget.toKaForbiddenNamedArgumentsTarget(): KaForbiddenNamedArgumentsTarget = when (this) {
    ForbiddenNamedArgumentsTarget.NON_KOTLIN_FUNCTION -> KaForbiddenNamedArgumentsTarget.NON_KOTLIN_FUNCTION
    ForbiddenNamedArgumentsTarget.INVOKE_ON_FUNCTION_TYPE -> KaForbiddenNamedArgumentsTarget.INVOKE_ON_FUNCTION_TYPE
    ForbiddenNamedArgumentsTarget.EXPECTED_CLASS_MEMBER -> KaForbiddenNamedArgumentsTarget.EXPECTED_CLASS_MEMBER
}

internal fun ExpectActualMatchingCompatibility.toKaExpectActualMatchingCompatibility(): KaExpectActualMatchingCompatibility = when (this) {
    ExpectActualMatchingCompatibility.CallableKind -> KaExpectActualMatchingCompatibility.CALLABLE_KIND
    ExpectActualMatchingCompatibility.ActualJavaField -> KaExpectActualMatchingCompatibility.ACTUAL_JAVA_FIELD
    ExpectActualMatchingCompatibility.ParameterShape -> KaExpectActualMatchingCompatibility.PARAMETER_SHAPE
    ExpectActualMatchingCompatibility.ParameterCount -> KaExpectActualMatchingCompatibility.PARAMETER_COUNT
    ExpectActualMatchingCompatibility.ContextParameterCount -> KaExpectActualMatchingCompatibility.CONTEXT_PARAMETER_COUNT
    ExpectActualMatchingCompatibility.FunctionTypeParameterCount -> KaExpectActualMatchingCompatibility.FUNCTION_TYPE_PARAMETER_COUNT
    ExpectActualMatchingCompatibility.ParameterTypes -> KaExpectActualMatchingCompatibility.PARAMETER_TYPES
    ExpectActualMatchingCompatibility.ParameterNames -> KaExpectActualMatchingCompatibility.PARAMETER_NAMES
    ExpectActualMatchingCompatibility.ContextParameterTypes -> KaExpectActualMatchingCompatibility.CONTEXT_PARAMETER_TYPES
    ExpectActualMatchingCompatibility.FunctionTypeParameterUpperBounds ->
        KaExpectActualMatchingCompatibility.FUNCTION_TYPE_PARAMETER_UPPER_BOUNDS
    ExpectActualMatchingCompatibility.MatchedSuccessfully -> KaExpectActualMatchingCompatibility.MATCHED_SUCCESSFULLY
}

internal fun ExpectActualAnnotationsIncompatibilityType<FirAnnotation>.toKaExpectActualAnnotationsIncompatibilityType(
    builder: KaSymbolByFirBuilder,
): KaExpectActualAnnotationsIncompatibilityType = context(builder.analysisSession) {
    return when (this) {
        is ExpectActualAnnotationsIncompatibilityType.MissingOnActual ->
            KaExpectActualAnnotationsIncompatibilityType.MissingOnActual(expectAnnotation.toKaAnnotation())
        is ExpectActualAnnotationsIncompatibilityType.DifferentOnActual ->
            KaExpectActualAnnotationsIncompatibilityType.DifferentOnActual(
                expectAnnotation.toKaAnnotation(),
                actualAnnotation.toKaAnnotation(),
            )
    }
}

internal fun IncompatibleVersionErrorData<*>.toKaIncompatibleVersionErrorData(): KaIncompatibleVersionErrorData {
    return KaIncompatibleVersionErrorData(
        actualVersion = actualVersion.toString(),
        compilerVersion = compilerVersion.toString(),
        languageVersion = languageVersion.toString(),
        expectedVersion = expectedVersion.toString(),
        filePath = filePath,
    )
}

internal fun VersionRequirement.Version.toMavenComparableVersion(): MavenComparableVersion = MavenComparableVersion(asString())

internal fun FirModuleData.toKaModule(): KaModule = (this as LLFirModuleData).ktModule
