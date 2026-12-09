/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.types

import org.jetbrains.kotlin.builtins.PrimitiveType
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.descriptors.*
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.SessionHolder
import org.jetbrains.kotlin.fir.StandardTypes
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.declarations.utils.*
import org.jetbrains.kotlin.fir.expressions.*
import org.jetbrains.kotlin.fir.resolve.fullyExpandedType
import org.jetbrains.kotlin.fir.resolve.substitution.ConeSubstitutor
import org.jetbrains.kotlin.fir.resolve.substitution.substitutorByMap
import org.jetbrains.kotlin.fir.resolve.symbol
import org.jetbrains.kotlin.fir.resolve.toSymbol
import org.jetbrains.kotlin.fir.resolve.typeParameterSymbol
import org.jetbrains.kotlin.fir.symbols.asCone
import org.jetbrains.kotlin.fir.symbols.impl.*
import org.jetbrains.kotlin.fir.symbols.lazyResolveToPhase
import org.jetbrains.kotlin.fir.utils.exceptions.withFirLookupTagEntry
import org.jetbrains.kotlin.name.*
import org.jetbrains.kotlin.types.TypeCheckerState
import org.jetbrains.kotlin.types.TypeCheckerState.SupertypesPolicy.DoCustomTransform
import org.jetbrains.kotlin.types.TypeCheckerState.SupertypesPolicy.LowerIfFlexible
import org.jetbrains.kotlin.types.TypeSystemCommonBackendContext
import org.jetbrains.kotlin.types.model.*
import org.jetbrains.kotlin.utils.exceptions.errorWithAttachment
import org.jetbrains.kotlin.fir.expressions.withNewTypeSince as coneWithNewTypeSince

interface ConeTypeContext : TypeSystemContext, TypeSystemOptimizationContext, TypeCheckerProviderContext, TypeSystemCommonBackendContext,
    SessionHolder {
    override val session: FirSession

    override fun TypeConstructorMarker.isIntegerLiteralTypeConstructor(): Boolean {
        return this is ConeIntegerLiteralType
    }

    override fun TypeConstructorMarker.isIntegerLiteralConstantTypeConstructor(): Boolean {
        return this is ConeIntegerLiteralConstantType
    }

    override fun TypeConstructorMarker.isIntegerConstantOperatorTypeConstructor(): Boolean {
        return this is ConeIntegerConstantOperatorType
    }

    override fun TypeConstructorMarker.isLocalType(): Boolean {
        if (this !is ConeClassLikeLookupTag) return false
        return toSymbol(session)?.isLocal == true
    }

    override fun TypeConstructorMarker.isAnonymous(): Boolean {
        if (this !is ConeClassLikeLookupTag) return false
        return isAnonymousClass()
    }

    override val TypeVariableTypeConstructorMarker.typeParameter: ConeTypeParameterLookupTag?
        get() {
            require(this is ConeTypeVariableTypeConstructor)
            return this.originalTypeParameter?.asCone()
        }

    override fun RigidTypeMarker.possibleIntegerTypes(): Collection<ConeClassLikeType> {
        return (this as? ConeIntegerLiteralType)?.possibleTypes ?: emptyList()
    }

    override fun RigidTypeMarker.fastCorrespondingSupertypes(constructor: TypeConstructorMarker): List<ConeClassLikeType>? {
        require(this is ConeKotlinType)
        return session.correspondingSupertypesCache.getCorrespondingSupertypes(this, constructor)
    }

    override fun RigidTypeMarker.isIntegerLiteralType(): Boolean {
        return this is ConeIntegerLiteralType
    }

    override fun KotlinTypeMarker.asRigidType(): ConeRigidType? {
        require(this is ConeKotlinType)
        return when (this) {
            is ConeClassLikeType -> fullyExpandedType()
            is ConeRigidType -> this
            is ConeFlexibleType -> null
        }
    }

    override fun KotlinTypeMarker.asFlexibleType(): ConeFlexibleType? {
        return this as? ConeFlexibleType
    }

    override fun KotlinTypeMarker.isError(): Boolean {
        return this is ConeErrorType || this.typeConstructor().isError() ||
                (this is ConeClassLikeType && this.lookupTag is ConeClassLikeErrorLookupTag) ||
                (this is ConeDefinitelyNotNullType && this.original is ConeErrorType)
    }

    override fun KotlinTypeMarker.isUninferredParameter(): Boolean {
        return this is ConeErrorType && this.isUninferredParameter
    }

    override fun FlexibleTypeMarker.asDynamicType(): ConeDynamicType? {
        return this as? ConeDynamicType
    }

    override fun KotlinTypeMarker.isRawType(): Boolean {
        require(this is ConeKotlinType)
        return this.isRaw()
    }

    override fun FlexibleTypeMarker.upperBound(): ConeRigidType {
        require(this is ConeFlexibleType)
        return this.upperBound
    }

    override fun FlexibleTypeMarker.lowerBound(): ConeRigidType {
        require(this is ConeFlexibleType)
        return this.lowerBound
    }

    override fun SimpleTypeMarker.asCapturedType(): ConeCapturedType? {
        return this as? ConeCapturedType
    }

    override fun RigidTypeMarker.asDefinitelyNotNullType(): ConeDefinitelyNotNullType? {
        return this as? ConeDefinitelyNotNullType
    }

    override fun KotlinTypeMarker.isMarkedNullable(): Boolean {
        require(this is ConeKotlinType)
        return fullyExpandedType().isMarkedNullable
    }

    override fun RigidTypeMarker.withNullability(nullable: Boolean): ConeRigidType {
        require(this is ConeKotlinType)
        return fullyExpandedType().withNullability(nullable, session.typeContext) as ConeRigidType
    }

    override fun RigidTypeMarker.typeConstructor(): ConeTypeConstructorMarker {
        require(this is ConeRigidType)
        return this.getConstructor()
    }

    override fun CapturedTypeMarker.typeConstructor(): ConeCapturedTypeConstructor {
        require(this is ConeCapturedType)
        return this.constructor
    }

    override fun CapturedTypeMarker.captureStatus(): CaptureStatus {
        require(this is ConeCapturedType)
        return this.constructor.captureStatus
    }

    override fun CapturedTypeMarker.isOldCapturedType(): Boolean = false

    override fun CapturedTypeConstructorMarker.projection(): ConeTypeProjection {
        require(this is ConeCapturedTypeConstructor)
        return this.projection
    }

    override fun KotlinTypeMarker.argumentsCount(): Int {
        require(this is ConeKotlinType)
        return this.typeArguments.size
    }

    override fun KotlinTypeMarker.getArgument(index: Int): ConeTypeProjection {
        require(this is ConeKotlinType)
        return this.typeArguments.getOrNull(index) ?: ConeStarProjection
    }

    override fun KotlinTypeMarker.getArguments(): List<ConeTypeProjection> {
        require(this is ConeKotlinType)
        return this.typeArguments.toList()
    }

    override fun KotlinTypeMarker.asTypeArgument(): ConeKotlinType {
        require(this is ConeKotlinType)
        return this
    }

    override fun CapturedTypeMarker.lowerType(): ConeKotlinType? {
        require(this is ConeCapturedType)
        return this.constructor.lowerType
    }

    override fun TypeArgumentMarker.isStarProjection(): Boolean {
        return this is ConeStarProjection
    }

    override fun TypeArgumentMarker.getVariance(): TypeVariance {
        require(this is ConeKotlinTypeProjection)

        return when (this.kind) {
            ProjectionKind.STAR -> error("Nekorrektno (c) Stas")
            ProjectionKind.IN -> TypeVariance.IN
            ProjectionKind.OUT -> TypeVariance.OUT
            ProjectionKind.INVARIANT -> TypeVariance.INV
        }
    }

    override fun TypeArgumentMarker.getType(): ConeKotlinType? {
        require(this is ConeTypeProjection)
        return this.type
    }

    override fun TypeArgumentMarker.replaceType(newType: KotlinTypeMarker): ConeKotlinTypeProjection {
        require(this is ConeKotlinTypeProjection)
        require(newType is ConeKotlinType)
        return when (this) {
            is ConeKotlinType -> newType
            is ConeKotlinTypeProjectionOut -> ConeKotlinTypeProjectionOut(newType)
            is ConeKotlinTypeProjectionIn -> ConeKotlinTypeProjectionIn(newType)
            is ConeKotlinTypeConflictingProjection -> ConeKotlinTypeConflictingProjection(newType)
        }
    }

    override fun TypeConstructorMarker.parametersCount(): Int {
        require(this is ConeTypeConstructorMarker)
        return when (this) {
            is ConeCapturedTypeConstructor,
            is ConeTypeVariableTypeConstructor,
            is ConeIntersectionType,
            is ConeUnionType,
                -> 0
            is ConeClassifierLookupTag -> {
                when (val symbol = toSymbol(session)) {
                    is FirAnonymousObjectSymbol -> symbol.fir.typeParameters.size
                    is FirRegularClassSymbol -> symbol.fir.typeParameters.size
                    is FirTypeAliasSymbol -> symbol.fir.typeParameters.size
                    is FirTypeParameterSymbol, null -> 0
                }
            }
            is ConeIntegerLiteralType -> 0
            is ConeStubTypeConstructor -> 0
        }
    }

    override fun TypeConstructorMarker.getParameter(index: Int): ConeTypeParameterLookupTag {
        return when (val symbol = toClassLikeSymbol()) {
            is FirAnonymousObjectSymbol -> symbol.fir.typeParameters[index].symbol.toLookupTag()
            is FirRegularClassSymbol -> symbol.fir.typeParameters[index].symbol.toLookupTag()
            is FirTypeAliasSymbol -> symbol.fir.typeParameters[index].symbol.toLookupTag()
            else -> errorWithAttachment("Unexpected FirClassLikeSymbol $symbol for ${this::class}") {
                withFirLookupTagEntry("lookupTag", this@getParameter as? ConeClassLikeLookupTag)
            }
        }
    }

    override fun TypeConstructorMarker.getParameters(): List<ConeTypeParameterLookupTag> {
        return when (val symbol = toClassLikeSymbol()) {
            is FirAnonymousObjectSymbol -> symbol.fir.typeParameters.map { it.symbol.toLookupTag() }
            is FirRegularClassSymbol -> symbol.fir.typeParameters.map { it.symbol.toLookupTag() }
            is FirTypeAliasSymbol -> symbol.fir.typeParameters.map { it.symbol.toLookupTag() }
            else -> emptyList()
        }
    }

    fun TypeConstructorMarker.toClassLikeSymbol(): FirClassLikeSymbol<*>? = (this as? ConeClassLikeLookupTag)?.toSymbol(session)

    override fun TypeConstructorMarker.supertypes(): Collection<ConeKotlinType> {
        require(this is ConeTypeConstructorMarker)
        return when (this) {
            is ConeStubTypeConstructor -> listOf(StandardTypes.NullableAny)
            is ConeTypeVariableTypeConstructor -> emptyList()
            is ConeClassifierLookupTag -> {
                when (val symbol = toSymbol(session).also { it?.lazyResolveToPhase(FirResolvePhase.TYPES) }) {
                    is FirTypeParameterSymbol -> symbol.resolvedBounds.map { it.coneType }
                    is FirClassSymbol<*> -> symbol.fir.superConeTypes
                    is FirTypeAliasSymbol -> listOfNotNull(symbol.fir.expandedConeType)
                    null -> listOf(StandardTypes.Any)
                }
            }
            is ConeCapturedTypeConstructor -> supertypes.orEmpty()
            is ConeIntersectionType -> intersectedTypes
            is ConeUnionType -> if (primaryType.canBeNull(session)) {
                [StandardTypes.NullableAny]
            } else {
                [StandardTypes.Any]
            }
            is ConeIntegerLiteralType -> supertypes
        }
    }

    override fun TypeConstructorMarker.isIntersection(): Boolean {
        return this is ConeIntersectionType
    }

    override fun TypeConstructorMarker.isUnion(): Boolean {
        return this is ConeUnionType
    }

    override fun TypeConstructorMarker.getPrimaryTypeOfUnion(): KotlinTypeMarker? {
        return (this as? ConeUnionType)?.primaryType
    }

    override fun TypeConstructorMarker.getRichErrorsOfUnion(): List<KotlinTypeMarker> {
        return (this as? ConeUnionType)?.richErrorTypes.orEmpty()
    }

    override fun TypeConstructorMarker.isClassTypeConstructor(): Boolean {
        // See KT-55383
        return this is ConeClassLikeLookupTag || this is ConeStubTypeConstructor
    }

    override fun TypeConstructorMarker.isInterface(): Boolean {
        return ((this as? ConeClassLikeLookupTag)?.toClassLikeSymbol()?.fir as? FirClass)?.classKind == ClassKind.INTERFACE
    }

    override fun TypeParameterMarker.getVariance(): TypeVariance {
        require(this is ConeTypeParameterLookupTag)
        return this.symbol.fir.variance.convertVariance()
    }

    override fun TypeParameterMarker.upperBoundCount(): Int {
        require(this is ConeTypeParameterLookupTag)
        return this.symbol.fir.bounds.size
    }

    override fun TypeParameterMarker.getUpperBound(index: Int): ConeKotlinType {
        require(this is ConeTypeParameterLookupTag)
        return this.bounds()[index].coneType
    }

    override fun TypeParameterMarker.getUpperBounds(): List<ConeKotlinType> {
        require(this is ConeTypeParameterLookupTag)
        return this.bounds().map { it.coneType }
    }

    override fun TypeParameterMarker.getTypeConstructor(): ConeTypeParameterLookupTag {
        require(this is ConeTypeParameterLookupTag)
        return this
    }

    override fun TypeParameterMarker.hasRecursiveBounds(selfConstructor: TypeConstructorMarker?): Boolean {
        require(this is ConeTypeParameterLookupTag)
        this.typeParameterSymbol.lazyResolveToPhase(FirResolvePhase.TYPES)
        return this.bounds().any { typeRef ->
            typeRef.coneType.contains { it.typeConstructor() == this.getTypeConstructor() }
                    && (selfConstructor == null || typeRef.coneType.typeConstructor() == selfConstructor)
        }
    }

    override fun areEqualTypeConstructors(c1: TypeConstructorMarker, c2: TypeConstructorMarker): Boolean {
        return c1 == c2
    }

    override fun TypeConstructorMarker.isDenotable(): Boolean {
        require(this is ConeTypeConstructorMarker)
        return when (this) {
            is ConeClassifierLookupTag -> this !is ConeClassLikeErrorLookupTag
            is ConeUnionType -> true

            is ConeStubTypeConstructor,
            is ConeCapturedTypeConstructor,
            is ConeTypeVariableTypeConstructor,
            is ConeIntegerLiteralType,
            is ConeIntersectionType,
                -> false
        }
    }

    override fun TypeConstructorMarker.isCommonFinalClassConstructor(): Boolean {
        val symbol = toClassLikeSymbol() ?: return false
        if (symbol is FirAnonymousObjectSymbol) return true
        val classSymbol = symbol as? FirRegularClassSymbol ?: return false
        val fir = classSymbol.fir
        return fir.modality == Modality.FINAL &&
                fir.classKind != ClassKind.ENUM_ENTRY &&
                fir.classKind != ClassKind.ANNOTATION_CLASS
    }

    override fun captureFromExpression(type: KotlinTypeMarker): ConeKotlinType? {
        require(type is ConeKotlinType)
        return type.captureFromExpressionInternal()
    }

    override fun captureFromArguments(type: RigidTypeMarker, status: CaptureStatus): ConeRigidType? {
        require(type is ConeRigidType)
        return captureFromArgumentsInternal(type, status)
    }

    override fun RigidTypeMarker.asArgumentList(): ConeKotlinType {
        require(this is ConeKotlinType)
        return this
    }

    override fun identicalArguments(a: RigidTypeMarker, b: RigidTypeMarker): Boolean {
        require(a is ConeRigidType)
        require(b is ConeRigidType)
        return a.typeArguments === b.typeArguments
    }

    override fun TypeConstructorMarker.isClassWithId(classId: ClassId): Boolean {
        return this is ConeClassLikeLookupTag && this.classId == classId
    }

    override fun TypeConstructorMarker.isRichErrorClass(): Boolean {
        return toFirRegularClass()?.isRichError == true
    }

    override fun KotlinTypeMarker.richErrorDimension(): RichErrorDimension {
        require(this is ConeKotlinType)
        return richErrorDimension(visitedTypeParameters = mutableSetOf())
    }

    override fun KotlinTypeMarker.orRichError(): ConeKotlinType {
        require(this is ConeKotlinType)
        return when {
            this is ConeUnionType -> ConeTypeUnifier.unify(primaryType, [StandardTypes.RichError], attributes, this@ConeTypeContext)
            isAnyOrNullableAny -> this
            !isMarkedNullable && richErrorDimension() == ERROR -> StandardTypes.RichError
            else -> ConeTypeUnifier.unify(this, [StandardTypes.RichError], ConeAttributes.Empty, this@ConeTypeContext)
        }
    }

    override fun KotlinTypeMarker.orNullableNonError(): ConeKotlinType? {
        require(this is ConeKotlinType)
        val richErrors = when {
            this is ConeUnionType -> if (primaryType.isNothing) richErrorTypes else return null
            !isMarkedNullable && richErrorDimension() == ERROR -> [this]
            else -> return null
        }
        return ConeTypeUnifier.unify(StandardTypes.NullableNonError, richErrors, ConeAttributes.Empty, this@ConeTypeContext)
    }

    private fun ConeKotlinType.richErrorDimension(visitedTypeParameters: MutableSet<FirTypeParameterSymbol>): RichErrorDimension {
        val dimension: RichErrorDimension = when (val type = fullyExpandedType()) {
            is ConeFlexibleType -> type.lowerBound.richErrorDimension(visitedTypeParameters)
            is ConeDefinitelyNotNullType -> type.original.richErrorDimension(visitedTypeParameters)
            is ConeUnionType -> if (type.primaryType.isNothing) ERROR else MIXED
            is ConeIntegerLiteralType -> NON_ERROR
            is ConeIntersectionType -> richErrorDimensionByUpperBounds(type.intersectedTypes, visitedTypeParameters)
            is ConeCapturedType -> richErrorDimensionByUpperBounds(type.constructor.supertypes.orEmpty(), visitedTypeParameters)
            is ConeStubType -> MIXED
            is ConeTypeVariableType -> error("Rich error dimension of a type variable is not defined until it's fixed: $type")
            is ConeTypeParameterType -> type.lookupTag.typeParameterSymbol.richErrorDimension(visitedTypeParameters)
            is ConeErrorType -> NON_ERROR
            is ConeClassLikeType -> {
                val symbol = type.lookupTag.toSymbol(session)
                when {
                    type.lookupTag.classId == StandardClassIds.Any -> MIXED
                    type.lookupTag.classId == StandardClassIds.RichError -> ERROR
                    symbol is FirRegularClassSymbol && symbol.isRichError -> ERROR
                    else -> NON_ERROR
                }
            }
        }

        // TODO: review
        // `E1?` is effectively `Nothing? | E1`
        return if (dimension == ERROR && isMarkedNullable) MIXED else dimension
    }

    private fun FirTypeParameterSymbol.richErrorDimension(visitedTypeParameters: MutableSet<FirTypeParameterSymbol>): RichErrorDimension {
        if (!visitedTypeParameters.add(this)) return MIXED
        return richErrorDimensionByUpperBounds(fir.bounds.mapNotNull { it.coneTypeOrNull }, visitedTypeParameters)
    }

    private fun richErrorDimensionByUpperBounds(
        bounds: Collection<ConeKotlinType>,
        visitedTypeParameters: MutableSet<FirTypeParameterSymbol>,
    ): RichErrorDimension {
        var result: RichErrorDimension = MIXED
        for (bound in bounds) {
            // TODO: review
            // A type variable among the bounds (e.g., in `Tv & Foo` or `CapturedType(out Tv)`) doesn't restrict the dimension yet
            if (bound.lowerBoundIfFlexible().originalIfDefinitelyNotNullable() is ConeTypeVariableType) continue
            when (bound.richErrorDimension(visitedTypeParameters)) {
                NON_ERROR -> return NON_ERROR
                ERROR -> result = ERROR
                MIXED -> {}
            }
        }
        return result
    }

    override fun KotlinTypeMarker.withNewTypeSince(languageFeature: Any, newType: KotlinTypeMarker): ConeKotlinType {
        require(this is ConeKotlinType)
        return coneWithNewTypeSince(languageFeature as LanguageFeature, newType as ConeKotlinType)
    }

    override fun RigidTypeMarker.isSingleClassifierType(): Boolean {
        if (isError()) return false
        require(this is ConeRigidType)
        return when (this) {
            is ConeLookupTagBasedType -> {
                val typeConstructor = this.typeConstructor()
                typeConstructor is ConeClassifierLookupTag
            }
            is ConeCapturedType -> true
            is ConeTypeVariableType -> false
            is ConeIntersectionType -> false
            is ConeUnionType -> false
            is ConeIntegerLiteralType -> true
            is ConeStubType -> true
            is ConeDefinitelyNotNullType -> true
        }
    }

    override fun SimpleTypeMarker.isPrimitiveType(): Boolean {
        if (this is ConeClassLikeType) {
            return isPrimitive
        }
        return false
    }

    override fun KotlinTypeMarker.getAttributes(): List<ConeAttribute<*>> {
        require(this is ConeKotlinType)
        return attributes.toList()
    }

    override fun RigidTypeMarker.isStubType(): Boolean {
        return this is ConeStubType
    }

    override fun RigidTypeMarker.isStubTypeForVariableInSubtyping(): Boolean {
        return this is ConeStubTypeForTypeVariableInSubtyping
    }

    override fun RigidTypeMarker.isStubTypeForBuilderInference(): Boolean {
        return false
    }

    override fun TypeConstructorMarker.unwrapStubTypeVariableConstructor(): ConeTypeConstructorMarker {
        require(this is ConeTypeConstructorMarker)
        if (this !is ConeStubTypeConstructor) return this
        if (this.isTypeVariableInSubtyping) return this
        if (this.isForFixation) return this
        return this.variable.typeConstructor
    }

    override fun intersectTypes(types: Collection<SimpleTypeMarker>): ConeSimpleKotlinType {
        @Suppress("UNCHECKED_CAST")
        return ConeTypeIntersector.intersectTypes(
            this, types as Collection<ConeSimpleKotlinType>
        ) as ConeSimpleKotlinType
    }

    override fun intersectTypes(types: Collection<KotlinTypeMarker>): ConeKotlinType {
        @Suppress("UNCHECKED_CAST")
        return ConeTypeIntersector.intersectTypes(this, types as Collection<ConeKotlinType>)
    }

    override fun KotlinTypeMarker.isNullableType(considerTypeVariableBounds: Boolean): Boolean {
        require(this is ConeKotlinType)
        return canBeNull(considerTypeVariableBounds)
    }

    override fun KotlinTypeMarker.isNullableType(): Boolean {
        return isNullableType(considerTypeVariableBounds = true)
    }

    private fun TypeConstructorMarker.toFirRegularClass(): FirRegularClass? {
        return toClassLikeSymbol()?.fir as? FirRegularClass
    }

    override fun nullableAnyType(): ConeClassLikeType = StandardTypes.NullableAny

    override fun arrayType(componentType: KotlinTypeMarker): ConeClassLikeType {
        require(componentType is ConeKotlinType)
        return componentType.createArrayType(nullable = false)
    }

    override fun KotlinTypeMarker.isArrayOrNullableArray(): Boolean {
        require(this is ConeKotlinType)
        return this.classId == StandardClassIds.Array
    }

    override fun TypeConstructorMarker.isFinalClassOrEnumEntryOrAnnotationClassConstructor(): Boolean {
        val firRegularClass = toFirRegularClass() ?: return false

        // NB: This API is used to determine if a given type [isMostPreciseCovariantArgument] (at `typeMappingUtil.kt`),
        // affecting the upper bound wildcard when mapping the enclosing type to [PsiType]. See KT-57578 for more details.
        // The counterpart in K1, [ClassicTypeSystemContext], uses [ClassDescriptor.isFinalClass] in `ModalityUtils.kt`,
        // which filters out `enum` class. It seems [ClassDescriptor.isFinalOrEnum] is for truly `final` class.
        // That is, the overall API name---isFinalClassOr...---is misleading.
        val classKind = firRegularClass.classKind
        return classKind.isEnumEntry ||
                classKind.isAnnotationClass ||
                classKind.isObject ||
                classKind.isClass && firRegularClass.symbol.modality == Modality.FINAL
    }

    override fun KotlinTypeMarker.hasAnnotation(fqName: FqName): Boolean {
        require(this is ConeKotlinType)
        val compilerAttribute = CompilerConeAttributes.compilerAttributeKeyByFqName[fqName]
        if (compilerAttribute != null) {
            return compilerAttribute in attributes
        }
        if (fqName == ParameterNameTypeAttribute.ANNOTATION_CLASS_ID.asSingleFqName()) {
            return ParameterNameTypeAttribute.KEY in attributes
        }
        return customAnnotations.any {
            it.resolvedType.fullyExpandedType().classId?.asSingleFqName() == fqName
        }
    }

    override fun KotlinTypeMarker.getAnnotationFirstArgumentValue(fqName: FqName): Any? {
        require(this is ConeKotlinType)
        // We don't check for compiler attributes because all of them doesn't have parameters
        val annotationCall = customAnnotations.firstOrNull {
            it.resolvedType.fullyExpandedType().classId?.asSingleFqName() == fqName
        } ?: return null

        if (annotationCall is FirAnnotationCall) {
            annotationCall.containingDeclarationSymbol.lazyResolveToPhase(FirResolvePhase.ANNOTATION_ARGUMENTS)
        }

        val argument = when (val argument = annotationCall.argumentMapping.mapping.values.firstOrNull() ?: return null) {
            is FirVarargArgumentsExpression -> argument.arguments.firstOrNull()
            is FirCollectionLiteral -> argument.arguments.firstOrNull()
            is FirNamedArgumentExpression -> argument.expression
            else -> argument
        } ?: return null
        return (argument as? FirLiteralExpression)?.value
    }

    override fun TypeConstructorMarker.getTypeParameterClassifier(): ConeTypeParameterLookupTag? {
        return this as? ConeTypeParameterLookupTag
    }

    override fun TypeConstructorMarker.isInlineClass(): Boolean {
        val symbol = toClassLikeSymbol()?.fullyExpandedClass(session) ?: return false
        return symbol.isInlineClass
    }

    override fun TypeConstructorMarker.getValueClassProperties(): List<Pair<Name, ConeRigidType>>? {
        val firClass = toClassLikeSymbol()?.fullyExpandedClass(session)?.fir ?: return null
        if (!firClass.isValue) return null
        return firClass.primaryConstructorIfAny(session)
            ?.valueParameterSymbols
            ?.map { it.name to it.resolvedReturnType as ConeRigidType }
            ?.takeIf { it.isNotEmpty() }
    }

    override fun TypeConstructorMarker.isInnerClass(): Boolean {
        return toFirRegularClass()?.isInner == true
    }

    override fun TypeParameterMarker.getRepresentativeUpperBound(): ConeKotlinType {
        require(this is ConeTypeParameterLookupTag)
        return this.bounds().getOrNull(0)?.coneType
            ?: StandardTypes.NullableAny
    }

    @Suppress("NOTHING_TO_INLINE")
    private inline fun ConeTypeParameterLookupTag.bounds(): List<FirTypeRef> = symbol.resolvedBounds

    override fun KotlinTypeMarker.getUnsubstitutedUnderlyingTypeInJvm(): ConeKotlinType? {
        require(this is ConeKotlinType)
        return unsubstitutedUnderlyingTypeForInlineClassInJvm(session)
    }

    override fun TypeConstructorMarker.getPrimitiveType(): PrimitiveType? =
        getClassFqNameUnsafe()?.let(StandardNames.FqNames.fqNameToPrimitiveType::get)

    override fun TypeConstructorMarker.getPrimitiveArrayType(): PrimitiveType? =
        getClassFqNameUnsafe()?.let(StandardNames.FqNames.arrayClassFqNameToPrimitiveType::get)

    override fun TypeConstructorMarker.isUnderKotlinPackage(): Boolean =
        getClassFqNameUnsafe()?.startsWith(StandardClassIds.BASE_KOTLIN_PACKAGE.shortName()) == true

    override fun TypeConstructorMarker.getClassFqNameUnsafe(): FqNameUnsafe? {
        if (this !is ConeClassLikeLookupTag) return null
        return classId.asSingleFqName().toUnsafe()
    }

    override fun TypeParameterMarker.getName(): Name = this.asCone().name

    override fun TypeParameterMarker.isReified(): Boolean {
        require(this is ConeTypeParameterLookupTag)
        return typeParameterSymbol.fir.isReified
    }

    override fun KotlinTypeMarker.isInterfaceOrAnnotationClass(): Boolean {
        val classKind = typeConstructor().toFirRegularClass()?.classKind ?: return false
        return classKind == ClassKind.ANNOTATION_CLASS || classKind == ClassKind.INTERFACE
    }

    override fun TypeConstructorMarker.isError(): Boolean {
        return false
    }

    override fun substitutionSupertypePolicy(type: RigidTypeMarker): TypeCheckerState.SupertypesPolicy {
        if (type.argumentsCount() == 0) return LowerIfFlexible
        require(type is ConeKotlinType)
        val declaration = when (type) {
            is ConeClassLikeType -> type.lookupTag.toSymbol(session)?.fir
            else -> null
        }

        val substitutor = if (declaration is FirTypeParameterRefsOwner) {
            val substitution =
                declaration.typeParameters.zip(type.typeArguments).associate { [parameter, argument] ->
                    parameter.symbol to ((argument as? ConeKotlinTypeProjection)?.type
                        ?: StandardTypes.NullableAny)
                }
            substitutorByMap(substitution, session)
        } else {
            ConeSubstitutor.Empty
        }
        return object : DoCustomTransform() {
            override fun transformType(state: TypeCheckerState, type: KotlinTypeMarker): ConeRigidType {
                val lowerBound = type.lowerBoundIfFlexible()
                require(lowerBound is ConeRigidType)
                return substitutor.substituteOrSelf(lowerBound) as ConeRigidType
            }

        }
    }

    override fun KotlinTypeMarker.isTypeVariableType(): Boolean {
        return this is ConeTypeVariableType
    }
}
