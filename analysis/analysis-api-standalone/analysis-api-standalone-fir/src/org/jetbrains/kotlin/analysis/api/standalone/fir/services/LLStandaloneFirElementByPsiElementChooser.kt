/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.fir.services

import com.intellij.psi.util.parentsOfType
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.services.LLFirElementByPsiElementChooser
import org.jetbrains.kotlin.analysis.low.level.api.fir.util.errorWithFirSpecificEntries
import org.jetbrains.kotlin.builtins.functions.FunctionTypeKind
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.realPsi
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.psi.psiUtil.hasActualModifier
import org.jetbrains.kotlin.psi.psiUtil.hasExpectModifier
import org.jetbrains.kotlin.psi.psiUtil.hasSuspendModifier
import org.jetbrains.kotlin.types.Variance
import org.jetbrains.kotlin.utils.addIfNotNull
import org.jetbrains.kotlin.utils.addToStdlib.forEachZipped
import org.jetbrains.kotlin.utils.exceptions.errorWithAttachment
import org.jetbrains.kotlin.utils.exceptions.withPsiEntry

/**
 * In Standalone mode, deserialized elements don't have sources, so we need to implement [LLFirElementByPsiElementChooser] based on
 * component comparison (see [LLFirElementByPsiElementChooser]).
 *
 * TODO: KT-65836, We might be able to remove this service if stub-based deserialized symbol providers can be used in Standalone mode.
 */
@KaImplementationDetail
class LLStandaloneFirElementByPsiElementChooser : LLFirElementByPsiElementChooser() {
    override fun isMatchingValueParameter(psi: KtParameter, fir: FirValueParameter): Boolean {
        if (fir.realPsi != null) return fir.realPsi === psi

        if (!psi.hasDeserializedName(fir.name)) return false

        // Several unnamed context parameters `_` have the same name, so context parameters are matched by their positions as well.
        val psiContextParameterList = psi.parent as? KtContextParameterList ?: return true
        val firContextParameters = (fir.containingDeclarationSymbol as? FirCallableSymbol<*>)?.contextParameterSymbols ?: return false
        return psiContextParameterList.contextParameters.indexOf(psi) == firContextParameters.indexOf(fir.symbol)
    }

    /**
     * Whether [this] decompiled value parameter has the [name] of a deserialized one: the deserializers give unnamed context parameters
     * `_` the special name [SpecialNames.UNDERSCORE_FOR_UNUSED_VAR], while a regular parameter `` `_` `` keeps its name.
     *
     * The names are compared as strings: the deserializers make a name such as `<p>` special, while PSI makes it an identifier.
     */
    private fun KtParameter.hasDeserializedName(name: Name): Boolean =
        name.asString() == nameAsSafeName.asString() || name == SpecialNames.UNDERSCORE_FOR_UNUSED_VAR && this.name == "_"

    override fun isMatchingTypeParameter(psi: KtTypeParameter, fir: FirTypeParameter): Boolean {
        if (fir.realPsi != null) return fir.realPsi === psi

        return fir.name == psi.nameAsSafeName
    }

    override fun isMatchingEnumEntry(psi: KtEnumEntry, fir: FirEnumEntry): Boolean {
        if (fir.realPsi != null) return fir.realPsi === psi

        return fir.name == psi.nameAsName
    }

    // TODO: Use structural type comparison? We can potentially ignore components which don't factor into overload resolution, such as type
    //       annotations, because we only need to pick one FIR callable without a reasonable doubt and ambiguities cannot originate from
    //       libraries.
    override fun isMatchingCallableDeclaration(psi: KtCallableDeclaration, fir: FirCallableDeclaration): Boolean {
        if (fir.realPsi != null) return fir.realPsi === psi

        if (fir is FirConstructor && psi is KtConstructor<*>) {
            if (psi is KtPrimaryConstructor && fir.isPrimary) return true // There can only be one primary constructor.
            if (psi is KtPrimaryConstructor || fir.isPrimary) return false
        }

        if (!modifiersMatch(psi, fir)) return false
        if (!contextParametersMatch(psi, fir)) return false
        if (!receiverTypeMatches(psi, fir)) return false
        if (!returnTypesMatch(psi, fir)) return false
        if (!typeParametersMatch(psi, fir)) return false
        if (fir is FirFunction && !valueParametersMatch(psi, fir)) return false

        return true
    }

    private fun modifiersMatch(psi: KtCallableDeclaration, fir: FirCallableDeclaration): Boolean {
        // According to asymmetric logic in `PsiRawFirBuilder`.
        if (psi.parentsOfType<KtDeclaration>().any { it.hasExpectModifier() } != fir.symbol.rawStatus.isExpect) return false
        if (psi.hasActualModifier() != fir.symbol.rawStatus.isActual) return false
        return true
    }

    private fun receiverTypeMatches(psi: KtCallableDeclaration, fir: FirCallableDeclaration): Boolean {
        val psiReceiverTypeReference = psi.receiverTypeReference
        val firReceiverParameter = fir.receiverParameter
        if (psiReceiverTypeReference == null || firReceiverParameter == null) {
            return psiReceiverTypeReference == null && firReceiverParameter == null
        }
        return areSameTypes(psiReceiverTypeReference, firReceiverParameter.typeRef)
    }

    private fun returnTypesMatch(psi: KtCallableDeclaration, fir: FirCallableDeclaration): Boolean {
        if (psi is KtConstructor<*>) return true
        return areSameTypes(psi.typeReference!!, fir.returnTypeRef)
    }

    private fun typeParametersMatch(psiFunction: KtCallableDeclaration, firFunction: FirCallableDeclaration): Boolean {
        if (firFunction.typeParameters.size != psiFunction.typeParameters.size) return false
        val boundsByName = psiFunction.typeConstraints.groupBy { it.subjectTypeParameterName?.getReferencedName() }
        firFunction.typeParameters.forEachZipped(psiFunction.typeParameters) { expectedTypeParameter, candidateTypeParameter ->
            if (expectedTypeParameter.symbol.name.toString() != candidateTypeParameter.name) return false
            val candidateBounds = mutableListOf<KtTypeReference>()
            candidateBounds.addIfNotNull(candidateTypeParameter.extendsBound)
            boundsByName[candidateTypeParameter.name]?.forEach {
                candidateBounds.addIfNotNull(it.boundTypeReference)
            }
            val expectedBounds = expectedTypeParameter.symbol.resolvedBounds.withoutSoleDefaultBound()
            if (candidateBounds.size != expectedBounds.size) return false
            expectedBounds.forEachZipped(candidateBounds) { expectedBound, candidateBound ->
                if (!areSameTypes(candidateBound, expectedBound)) return false
            }
        }
        return true
    }

    /**
     * The decompiler omits a sole bound `Any?` without type annotations, because it's the default bound. It writes such a bound only if
     * more bounds follow it. This covers both the implicit default bound, which the deserializers add to a type parameter without bounds,
     * as in `fun <T> f()`, and an explicit one, which is serialized, as in `fun <T : Any?> f()`.
     */
    private fun List<FirResolvedTypeRef>.withoutSoleDefaultBound(): List<FirResolvedTypeRef> {
        val bound = singleOrNull()?.coneType ?: return this
        return if (bound.isNullableAny && bound.customAnnotations.isEmpty()) emptyList() else this
    }

    private fun valueParametersMatch(psiFunction: KtCallableDeclaration, firFunction: FirFunction): Boolean {
        return parametersMatch(firFunction.valueParameters, psiFunction.valueParameters)
    }

    private fun parametersMatch(firParameters: List<FirValueParameter>, psiParameters: List<KtParameter>): Boolean {
        if (firParameters.size != psiParameters.size) {
            return false
        }

        firParameters.forEachZipped(psiParameters) { expectedParameter, candidateParameter ->
            if (!candidateParameter.hasDeserializedName(expectedParameter.name)) return false
            if (expectedParameter.isVararg != candidateParameter.isVarArg) return false
            val candidateParameterType = candidateParameter.typeReference ?: return false
            if (!areSameTypes(candidateParameterType, expectedParameter.returnTypeRef, isVararg = expectedParameter.isVararg)) {
                return false
            }
        }

        return true
    }

    private fun contextParametersMatch(psiCallable: KtCallableDeclaration, firCallable: FirCallableDeclaration): Boolean {
        val contextParameterList = psiCallable.modifierList?.contextParameterList
        val firContextParameters = firCallable.contextParameters
        return when {
            contextParameterList == null -> firContextParameters.isEmpty()
            firContextParameters.isEmpty() -> false
            else -> parametersMatch(firContextParameters, contextParameterList.contextParameters)
        }
    }

    private fun areSameTypes(psiTypeReference: KtTypeReference, firTypeReference: FirTypeRef, isVararg: Boolean = false): Boolean {
        val renderedPsiType = psiTypeReference.renderTypeAsKotlinType()
        val renderedPsiParameterType = if (isVararg) renderedPsiType.asArrayType() else renderedPsiType
        return renderedPsiParameterType == firTypeReference.renderTypeAsKotlinType()
    }

    // The type references of decompiled declarations and the types of deserialized declarations are rendered in the same format, so
    // that the same types have the same renderings: classes are rendered with their fully qualified names (which decompiled
    // declarations use) and type annotations are omitted.

    @OptIn(KtExperimentalApi::class)
    private fun KtTypeReference.renderTypeAsKotlinType(): String {
        // Nested nullable types are flattened, and the `suspend` modifier of a function type can be on the nullable type, as in
        // `(suspend () -> Unit)?`.
        var isSuspend = allModifierLists.any { it.hasSuspendModifier() }
        var typeElement = typeElement
        val isNullable = typeElement is KtNullableType
        while (typeElement is KtNullableType) {
            isSuspend = isSuspend || typeElement.allModifierLists.any { it.hasSuspendModifier() }
            typeElement = typeElement.innerType
        }

        val rendered = when (typeElement) {
            is KtUserType -> renderUserType(typeElement)
            is KtFunctionType -> renderFunctionType(typeElement, isSuspend)
            is KtIntersectionType -> renderIntersectionType(typeElement)
            is KtUnionType -> renderUnionType(typeElement.types.map { it.renderTypeAsKotlinType() })
            is KtDynamicType -> DYNAMIC_TYPE
            else -> errorWithAttachment("Unsupported type element: ${typeElement?.let { it::class.simpleName }}") {
                withPsiEntry("typeReference", this@renderTypeAsKotlinType)
            }
        }
        return rendered.withNullability(isNullable)
    }

    /**
     * Renders [userType] with the type arguments of all its qualifier parts, from the innermost to the outermost one: a cone type of an
     * inner class has the type arguments of its outer classes after its own ones, e.g., `Outer<A>.Inner<B>` has `<B, A>`.
     */
    private fun renderUserType(userType: KtUserType): String {
        val qualifierParts = generateSequence(userType) { it.qualifier }.toList()
        val name = qualifierParts.asReversed().joinToString(separator = ".") { part ->
            part.referencedName ?: errorWithAttachment("Incomplete user type") {
                withPsiEntry("userType", userType)
            }
        }
        return renderClassType(name, qualifierParts.flatMap { it.typeArguments }.map { it.renderTypeAsKotlinType() })
    }

    /**
     * Renders [functionType] as its function class type, whose type arguments are [KtFunctionType.getTypeArgumentsAsTypes]: the types of
     * the context parameters, the receiver, the value parameters and the return type, in this order.
     */
    private fun renderFunctionType(functionType: KtFunctionType, isSuspend: Boolean): String {
        val argumentTypeReferences = functionType.typeArgumentsAsTypes
        val functionTypeKind = if (isSuspend) FunctionTypeKind.SuspendFunction else FunctionTypeKind.Function
        return renderClassType(
            functionTypeKind.numberedClassId(argumentTypeReferences.size - 1).asFqNameString(),
            argumentTypeReferences.map { it.renderTypeAsKotlinType() },
        )
    }

    /**
     * Decompiled declarations only have intersection types as definitely non-nullable types `T & kotlin.Any`.
     */
    private fun renderIntersectionType(intersectionType: KtIntersectionType): String {
        val leftTypeReference = intersectionType.getLeftTypeRef()
        val rightTypeReference = intersectionType.getRightTypeRef()
        if (leftTypeReference == null || rightTypeReference == null) {
            errorWithAttachment("Incomplete intersection type") {
                withPsiEntry("intersectionType", intersectionType)
            }
        }
        return renderIntersectionType(leftTypeReference.renderTypeAsKotlinType(), rightTypeReference.renderTypeAsKotlinType())
    }

    private fun KtTypeProjection.renderTypeAsKotlinType(): String {
        val variance = when (projectionKind) {
            KtProjectionKind.STAR -> return STAR_PROJECTION
            KtProjectionKind.IN -> Variance.IN_VARIANCE
            KtProjectionKind.OUT -> Variance.OUT_VARIANCE
            KtProjectionKind.NONE -> Variance.INVARIANT
        }
        val typeReference = typeReference ?: errorWithAttachment("Type projection without a type") {
            withPsiEntry("typeProjection", this@renderTypeAsKotlinType)
        }
        return renderTypeProjection(variance, typeReference.renderTypeAsKotlinType())
    }

    private fun FirTypeRef.renderTypeAsKotlinType(): String {
        if (this !is FirResolvedTypeRef) {
            errorWithFirSpecificEntries("Type references of deserialized declarations should be resolved", fir = this)
        }
        return coneType.renderTypeAsKotlinType()
    }

    private fun String.asArrayType(): String =
        arrayTypeByElementType[this]
            ?: renderClassType(StandardClassIds.Array.asFqNameString(), listOf(renderTypeProjection(Variance.OUT_VARIANCE, this)))

    private fun ConeKotlinType.renderTypeAsKotlinType(): String {
        val rendered = when (this) {
            is ConeClassLikeType -> renderClassType(lookupTag.classId.asFqNameString(), renderTypeArguments())
            is ConeTypeVariableType -> typeConstructor.name.asString()
            is ConeLookupTagBasedType -> lookupTag.name.asString()
            is ConeDefinitelyNotNullType -> renderIntersectionType(original.renderTypeAsKotlinType(), StandardClassIds.Any.asFqNameString())

            // Must precede `ConeFlexibleType`, as `dynamic` is a flexible type with the bounds `Nothing` and `Any?`
            is ConeDynamicType -> DYNAMIC_TYPE

            // NOTE: Flexible types can occur not only as implicit return types,
            // but also as implicit parameter types, for example in setters with implicit types
            // Since the Kotlin decompiler always renders flexible types as their lower bounds, we can do the same here. The lower bound
            // is rendered with its own nullability, so it's returned as is.
            is ConeFlexibleType -> return lowerBound.renderTypeAsKotlinType()

            // A union type is nullable if its primary type is, which is rendered with its own nullability, so the union is returned as is
            is ConeUnionType -> return renderUnionType((listOf(primaryType) + richErrorTypes).map { it.renderTypeAsKotlinType() })

            else -> errorWithFirSpecificEntries("Type should not be present in Kotlin declaration", coneType = this)
        }
        return rendered.withNullability(isMarkedNullable)
    }

    /**
     * The decompiler writes a suspend function type with a star-projected return type, as `MySuspendAlias<*>` for
     * `typealias MySuspendAlias<T> = suspend () -> T`, as a function type with the return type `kotlin.Any?`. A function type can't have
     * star projections, so if a parameter type is star-projected as well, the decompiler writes the `SuspendFunctionN` type as is.
     */
    private fun ConeClassLikeType.renderTypeArguments(): List<String> {
        val renderedTypeArguments = typeArguments.map { it.renderTypeAsKotlinType() }
        val parameterTypeArguments = typeArguments.dropLast(1)
        val hasOnlyStarProjectedReturnType = typeArguments.lastOrNull() == ConeStarProjection &&
                parameterTypeArguments.none { it == ConeStarProjection }
        val isSuspendFunctionType = lookupTag.classId == FunctionTypeKind.SuspendFunction.numberedClassId(parameterTypeArguments.size)
        if (!hasOnlyStarProjectedReturnType || !isSuspendFunctionType) return renderedTypeArguments

        return renderedTypeArguments.dropLast(1) + StandardClassIds.Any.asFqNameString().withNullability(isNullable = true)
    }

    private fun ConeTypeProjection.renderTypeAsKotlinType(): String = when (this) {
        ConeStarProjection -> STAR_PROJECTION
        is ConeKotlinTypeProjectionIn -> renderTypeProjection(Variance.IN_VARIANCE, type.renderTypeAsKotlinType())
        is ConeKotlinTypeProjectionOut -> renderTypeProjection(Variance.OUT_VARIANCE, type.renderTypeAsKotlinType())
        is ConeKotlinTypeConflictingProjection -> "CONFLICTING-PROJECTION ${type.renderTypeAsKotlinType()}"
        is ConeKotlinType -> renderTypeAsKotlinType()
    }

    private fun renderClassType(name: String, typeArguments: List<String>): String =
        if (typeArguments.isEmpty()) name else typeArguments.joinToString(prefix = "$name<", postfix = ">")

    private fun renderTypeProjection(variance: Variance, renderedType: String): String =
        if (variance == Variance.INVARIANT) renderedType else "${variance.label} $renderedType"

    private fun renderIntersectionType(renderedLeftType: String, renderedRightType: String): String =
        "$renderedLeftType & $renderedRightType"

    /**
     * Renders a union type from its [renderedComponentTypes]: its primary type followed by its error types, in their order in decompiled
     * declarations, which is also the one of deserialized union types.
     */
    private fun renderUnionType(renderedComponentTypes: List<String>): String =
        renderedComponentTypes.joinToString(separator = " | ")

    private fun String.withNullability(isNullable: Boolean): String = if (isNullable) "$this?" else this

    private companion object {
        private const val STAR_PROJECTION = "*"
        private const val DYNAMIC_TYPE = "dynamic"

        private val arrayTypeByElementType: Map<String, String> =
            (StandardClassIds.primitiveArrayTypeByElementType + StandardClassIds.unsignedArrayTypeByElementType).entries
                .associate { [elementClassId, arrayClassId] -> elementClassId.asFqNameString() to arrayClassId.asFqNameString() }
    }
}
