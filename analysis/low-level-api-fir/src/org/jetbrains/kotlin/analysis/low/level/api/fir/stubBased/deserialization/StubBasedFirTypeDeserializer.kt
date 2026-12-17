/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
@file:OptIn(KtImplementationDetail::class, KtExperimentalApi::class)

package org.jetbrains.kotlin.analysis.low.level.api.fir.stubBased.deserialization

import com.intellij.psi.PsiElement
import org.jetbrains.kotlin.KtRealPsiSourceElement
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.fir.FirModuleData
import org.jetbrains.kotlin.fir.computeTypeAttributes
import org.jetbrains.kotlin.fir.declarations.FirDeclarationOrigin
import org.jetbrains.kotlin.fir.declarations.FirResolvePhase
import org.jetbrains.kotlin.fir.declarations.FirTypeParameterRefsOwner
import org.jetbrains.kotlin.fir.declarations.builder.FirTypeParameterBuilder
import org.jetbrains.kotlin.fir.declarations.utils.addDefaultBoundIfNecessary
import org.jetbrains.kotlin.fir.diagnostics.ConeSimpleDiagnostic
import org.jetbrains.kotlin.fir.diagnostics.DiagnosticKind
import org.jetbrains.kotlin.fir.expressions.FirAnnotation
import org.jetbrains.kotlin.fir.expressions.builder.buildAnnotation
import org.jetbrains.kotlin.fir.expressions.builder.buildAnnotationArgumentMapping
import org.jetbrains.kotlin.fir.expressions.builder.buildLiteralExpression
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirTypeParameterSymbol
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.fir.types.builder.buildResolvedTypeRef
import org.jetbrains.kotlin.fir.utils.exceptions.withConeTypeEntry
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.psi.KtImplementationDetail
import org.jetbrains.kotlin.psi.psiUtil.hasSuspendModifier
import org.jetbrains.kotlin.psi.psiUtil.parentsWithSelf
import org.jetbrains.kotlin.psi.psiUtil.unwrapNullability
import org.jetbrains.kotlin.psi.stubs.KotlinUnionTypeStub
import org.jetbrains.kotlin.psi.stubs.impl.*
import org.jetbrains.kotlin.types.ConstantValueKind
import org.jetbrains.kotlin.types.Variance
import org.jetbrains.kotlin.utils.exceptions.errorWithAttachment
import org.jetbrains.kotlin.utils.exceptions.requireWithAttachment
import org.jetbrains.kotlin.utils.exceptions.withPsiEntry

internal class StubBasedFirTypeDeserializer(
    private val moduleData: FirModuleData,
    private val annotationDeserializer: StubBasedAnnotationDeserializer,
    private val parent: StubBasedFirTypeDeserializer?,
    private val containingSymbol: FirBasedSymbol<*>?,
    owner: KtTypeParameterListOwner?,
    initialOrigin: FirDeclarationOrigin
) {
    private val typeParametersByName: Map<String, FirTypeParameterSymbol>

    val ownTypeParameters: List<FirTypeParameterSymbol>
        get() = typeParametersByName.values.toList()

    init {
        val typeParameters = owner?.typeParameters
        if (!typeParameters.isNullOrEmpty()) {
            typeParametersByName = mutableMapOf()
            val builders = mutableListOf<FirTypeParameterBuilder>()
            for (typeParameter in typeParameters) {
                val name = typeParameter.nameAsSafeName
                val symbol = FirTypeParameterSymbol().also {
                    typeParametersByName[name.asString()] = it
                }

                builders += FirTypeParameterBuilder().apply {
                    source = KtRealPsiSourceElement(typeParameter)
                    moduleData = this@StubBasedFirTypeDeserializer.moduleData
                    resolvePhase = FirResolvePhase.ANALYZED_DEPENDENCIES
                    origin = initialOrigin
                    this.name = name
                    this.symbol = symbol
                    this.containingDeclarationSymbol = containingSymbol ?: errorWithAttachment("Top-level type parameter ???") {
                        withPsiEntry("owner", owner)
                        withPsiEntry("parameter", typeParameter)
                    }

                    variance = typeParameter.variance
                    isReified = typeParameter.hasModifier(KtTokens.REIFIED_KEYWORD)
                    annotations += annotationDeserializer.loadAnnotations(
                        ktAnnotated = typeParameter,
                        useSiteTargetFilter = StubBasedAnnotationDeserializer.TYPE_ANNOTATIONS_FILTER,
                    )
                }
            }

            for ([index, typeParameter] in typeParameters.withIndex()) {
                val builder = builders[index]
                builder.apply {
                    typeParameter.extendsBound?.let { bounds.add(typeRef(it)) }
                    owner.typeConstraints
                        .filter { it.subjectTypeParameterName?.getReferencedNameAsName() == typeParameter.nameAsName }
                        .forEach { typeConstraint -> typeConstraint.boundTypeReference?.let { bounds += typeRef(it) } }
                    addDefaultBoundIfNecessary()
                }.build()
            }
        } else {
            typeParametersByName = emptyMap()
        }
    }

    fun typeRef(typeReference: KtTypeReference): FirTypeRef = buildResolvedTypeRef {
        source = KtRealPsiSourceElement(typeReference)
        annotations += loadTypeAnnotations(typeReference)

        coneType = type(typeReference, annotations.computeTypeAttributes(moduleData.session, shouldExpandTypeAliases = false))
    }

    fun type(typeReference: KtTypeReference): ConeKotlinType {
        val annotations = loadTypeAnnotations(typeReference).toMutableList()

        val parentStub = typeReference.compiledStub.parentStub
        if (parentStub is KotlinParameterStubImpl) {
            parentStub.functionTypeParameterName?.let { paramName ->
                annotations += buildAnnotation {
                    annotationTypeRef = buildResolvedTypeRef {
                        coneType = StandardNames.FqNames.parameterNameClassId.toLookupTag()
                            .constructClassType()
                    }
                    this.argumentMapping = buildAnnotationArgumentMapping {
                        mapping[StandardNames.NAME] =
                            buildLiteralExpression(null, ConstantValueKind.String, paramName, setType = true)
                    }
                }
            }
        }
        return type(typeReference, annotations.computeTypeAttributes(moduleData.session, shouldExpandTypeAliases = false))
    }

    /**
     * Loads the type annotations of [typeReference], including the ones on its nullable type, where a nullable suspend function type
     * has its annotations next to `suspend`.
     */
    private fun loadTypeAnnotations(typeReference: KtTypeReference): List<FirAnnotation> {
        val nullableType = typeReference.typeElement as? KtNullableType
        return listOfNotNull(typeReference, nullableType).flatMap {
            annotationDeserializer.loadAnnotations(
                ktAnnotated = it,
                useSiteTargetFilter = StubBasedAnnotationDeserializer.TYPE_ANNOTATIONS_FILTER,
            )
        }
    }

    /**
     * Deserializes [type] with the source of its annotations at [source].
     *
     * As in `FirTypeDeserializer`, an upper bound of a flexible type and an abbreviation have no annotations of their own:
     * they get [attributes], the attributes of the lower bound or of the expanded type.
     */
    fun type(type: KotlinTypeBean, source: PsiElement, attributes: ConeAttributes = ConeAttributes.Empty): ConeKotlinType? {
        when (type) {
            is KotlinTypeParameterTypeBean -> {
                val lookupTag =
                    typeParametersByName[type.typeParameterName]?.toLookupTag() ?: parent?.typeParameterSymbol(type.typeParameterName)
                    ?: return null
                val typeAttributes = attributes.withAnnotations(type.annotations, source)
                return ConeTypeParameterType(lookupTag, isMarkedNullable = type.nullable, typeAttributes).let {
                    if (type.definitelyNotNull)
                        ConeDefinitelyNotNullType.create(it, moduleData.session.typeContext, avoidComprehensiveCheck = true) ?: it
                    else
                        it
                }
            }
            is KotlinClassTypeBean -> {
                return deserializeClassType(type, source, attributes)
            }
            is KotlinFlexibleTypeBean -> {
                val lowerBound = type(type.lowerBound, source, attributes).asRigidType
                val lowerBoundAnnotations = (type.lowerBound as? KotlinRigidTypeBean)?.typeAnnotations.orEmpty()
                val boundAttributes = attributes.withAnnotations(lowerBoundAnnotations, source)
                val upperBound = type(type.upperBound, source, boundAttributes).asRigidType
                return createFlexibleType(lowerBound, upperBound, type.isRaw)
            }
            is KotlinUnionTypeBean -> {
                // As a union shares its metadata type with its first component, the abbreviation of the union gets the attributes of the
                // first component
                val firstComponentAttributes = attributes.withAnnotations(type.typeAnnotations, source)

                return ConeTypeUnionizer.unionize(
                    components = listOf(type(type.primaryType, source, attributes) ?: return null) +
                            type.errorTypes.map { type(it, source) ?: return null },
                    attributes = ConeAttributes.Empty
                        .withAnnotations(type.annotations, source)
                        .withAbbreviation(type.abbreviatedType, source, firstComponentAttributes),
                    typeContext = moduleData.session.typeContext,
                )
            }
        }
    }

    /**
     * The annotations of the metadata type of [this] bean, which a union shares with its primary type.
     */
    private val KotlinRigidTypeBean.typeAnnotations: List<KotlinAnnotationBean>
        get() = when (this) {
            is KotlinUnionTypeBean -> primaryType.annotations
            else -> annotations
        }

    private fun ConeAttributes.withAnnotations(annotations: List<KotlinAnnotationBean>, source: PsiElement): ConeAttributes {
        if (annotations.isEmpty()) return this
        val firAnnotations = annotations.map { annotationDeserializer.deserializeAnnotation(source, it.classId, it.arguments) }
        return add(firAnnotations.computeTypeAttributes(moduleData.session, shouldExpandTypeAliases = false))
    }

    private val ConeKotlinType?.asRigidType: ConeRigidType
        get() = when (this) {
            is ConeRigidType -> this
            null, is ConeFlexibleType -> errorWithAttachment("Unexpected cone type ${this?.let { it::class.simpleName }}") {
                withConeTypeEntry("bound", this@asRigidType)
            }
        }

    private fun deserializeClassType(typeBean: KotlinClassTypeBean, source: PsiElement, attributes: ConeAttributes): ConeClassLikeType {
        val projections = typeBean.arguments.map { typeArgumentBean ->
            val kind = typeArgumentBean.projectionKind
            if (kind == KtProjectionKind.STAR) {
                return@map ConeStarProjection
            }
            val argBean = typeArgumentBean.type!!
            val lowerBound = type(argBean, source)
                ?: errorWithAttachment("Broken type argument ${typeArgumentBean.type?.let { it::class }}") {
                    withEntry("type", typeArgumentBean.type) { it.toString() }
                }
            typeArgument(lowerBound, kind)
        }

        val typeAttributes = attributes.withAnnotations(typeBean.annotations, source)
        return ConeClassLikeTypeImpl(
            typeBean.classId.toLookupTag(),
            projections.toTypedArray(),
            isMarkedNullable = typeBean.nullable,
            typeAttributes.withAbbreviation(typeBean.abbreviatedType, source),
        )
    }

    private fun type(typeReference: KtTypeReference, attributes: ConeAttributes): ConeKotlinType {
        val unwrappedTypeElement = typeReference.typeElement?.unwrapNullability()
        if (unwrappedTypeElement is KtDynamicType) {
            return ConeDynamicType.create(moduleData.session)
        }

        return when (unwrappedTypeElement) {
            is KtFunctionType -> deserializeFunctionType(typeReference, unwrappedTypeElement, attributes)
            is KtUserType -> deserializeUserType(typeReference, unwrappedTypeElement, attributes)
            is KtUnionType -> deserializeUnionType(unwrappedTypeElement, attributes)
            else -> simpleTypeOrError(typeReference, attributes)
        }
    }

    /**
     * The first component of a compiled union type is always its primary type, even if it is `Nothing`.
     * A flexible union type is a flexible type with the union as its lower bound, as in `FirTypeDeserializer`.
     */
    private fun deserializeUnionType(type: KtUnionType, attributes: ConeAttributes): ConeKotlinType {
        @Suppress("UNCHECKED_CAST")
        val unionTypeStub: KotlinUnionTypeStubImpl = (type as KtElementImplStub<KotlinUnionTypeStub>).compiledStub
        val componentTypeReferences = type.types
        requireWithAttachment(componentTypeReferences.size > 1, { "A union type must have a primary type and at least one error type" }) {
            withPsiEntry("unionType", type)
        }

        val firstComponentReference = componentTypeReferences.first()
        // As a union shares its metadata type with its first component,
        // its abbreviation and upper bound get the attributes of the first component
        val firstComponentAttributes = loadTypeAnnotations(firstComponentReference)
            .computeTypeAttributes(moduleData.session, shouldExpandTypeAliases = false)
            .withFunctionTypeAttributes(firstComponentReference.typeElement?.unwrapNullability())

        val unionType = ConeTypeUnionizer.unionize(
            components = componentTypeReferences.map { type(it) },
            attributes = attributes.withAbbreviation(unionTypeStub.abbreviatedType, type, firstComponentAttributes),
            typeContext = moduleData.session.typeContext,
        ).lowerBoundIfFlexible()

        val upperBoundTypeBean = unionTypeStub.upperBound ?: return unionType
        return ConeFlexibleType(unionType, type(upperBoundTypeBean, type, firstComponentAttributes).asRigidType, isTrivial = false)
    }

    private fun deserializeFunctionType(typeReference: KtTypeReference, type: KtFunctionType, attributes: ConeAttributes): ConeKotlinType {
        val functionTypeStub: KotlinFunctionTypeStubImpl = type.compiledStub
        val abbreviationAttributes = attributes.withFunctionTypeAttributes(type)
        val typeAttributes = attributes.withAbbreviation(functionTypeStub.abbreviatedType, typeReference, abbreviationAttributes)
        return simpleTypeOrError(typeReference, typeAttributes)
    }

    private fun deserializeUserType(typeReference: KtTypeReference, type: KtUserType, attributes: ConeAttributes): ConeKotlinType {
        val userTypeStub: KotlinUserTypeStubImpl = type.compiledStub
        val coneType = simpleTypeOrError(typeReference, attributes.withAbbreviation(userTypeStub.abbreviatedType, typeReference))

        val upperBoundTypeBean = userTypeStub.upperBound
        return if (upperBoundTypeBean != null) {
            val upperBoundType = type(upperBoundTypeBean, typeReference, attributes)

            // If an upper bound is specified, `typeReference` represents a flexible type. The cone type deserialized from `typeReference`
            // is defined as the lower bound of this flexible type.
            createFlexibleType(coneType, upperBoundType as ConeSimpleKotlinType, userTypeStub.isRaw)
        } else {
            coneType
        }
    }

    /**
     * Creates a flexible type, which is a raw type if [isRaw].
     *
     * Only class types can be the bounds of a raw type. A type whose lower bound is a union, such as `List | MyError` with a raw Java
     * `List`, stays a regular flexible type.
     */
    private fun createFlexibleType(lowerBound: ConeRigidType, upperBound: ConeRigidType, isRaw: Boolean): ConeFlexibleType = when {
        isRaw && lowerBound is ConeClassLikeType && upperBound is ConeClassLikeType -> ConeRawType.create(lowerBound, upperBound)
        else -> ConeFlexibleType(lowerBound, upperBound, isTrivial = false)
    }

    /**
     * Adds [abbreviatedType] with [abbreviationAttributes], which are [this] attributes by default.
     */
    private fun ConeAttributes.withAbbreviation(
        abbreviatedType: KotlinClassTypeBean?,
        source: PsiElement,
        abbreviationAttributes: ConeAttributes = this,
    ): ConeAttributes {
        if (abbreviatedType == null) return this
        return add(AbbreviatedTypeAttribute(deserializeClassType(abbreviatedType, source, abbreviationAttributes)))
    }

    private fun typeParameterSymbol(typeParameterName: String): ConeTypeParameterLookupTag? =
        typeParametersByName[typeParameterName]?.toLookupTag() ?: parent?.typeParameterSymbol(typeParameterName)

    fun FirClassLikeSymbol<*>.typeParameters(): List<FirTypeParameterSymbol> =
        (fir as? FirTypeParameterRefsOwner)?.typeParameters?.map { it.symbol }.orEmpty()

    private fun simpleType(typeReference: KtTypeReference, attributes: ConeAttributes): ConeRigidType? {
        val constructor = typeSymbol(typeReference) ?: return null
        val isNullable = typeReference.typeElement is KtNullableType
        if (constructor is ConeTypeParameterLookupTag) {
            return ConeTypeParameterType(constructor, isMarkedNullable = isNullable, attributes).let {
                if (typeReference.typeElement?.unwrapNullability() is KtIntersectionType) {
                    ConeDefinitelyNotNullType.create(it, moduleData.session.typeContext, avoidComprehensiveCheck = true) ?: it
                } else it
            }
        }
        if (constructor !is ConeClassLikeLookupTag) return null

        val typeElement = typeReference.typeElement?.unwrapNullability()
        val arguments = typeElement?.mapTypeArguments { argumentTypeReference, projectionKind ->
            if (projectionKind == KtProjectionKind.STAR) {
                ConeStarProjection
            } else {
                typeArgument(type(argumentTypeReference!!), projectionKind)
            }
        }?.toTypedArray() ?: errorWithAttachment("not supported ${typeElement?.let { it::class }}") {
            withPsiEntry("typeElement", typeElement)
        }

        return ConeClassLikeTypeImpl(
            constructor,
            arguments,
            isMarkedNullable = isNullable,
            attributes.withExtensionFunctionTypeIfNeeded(typeElement).withContextParametersFunctionTypeIfNeeded(typeElement),
        )
    }

    /**
     * Adds the attributes that the stubs of a function type keep as its syntax rather than as annotations.
     */
    private fun ConeAttributes.withFunctionTypeAttributes(typeElement: KtTypeElement?): ConeAttributes {
        if (typeElement == null) return this
        return withExtensionFunctionTypeIfNeeded(typeElement).withContextParametersFunctionTypeIfNeeded(typeElement)
    }

    private fun ConeAttributes.withExtensionFunctionTypeIfNeeded(typeElement: KtTypeElement): ConeAttributes {
        if (typeElement !is KtFunctionType) return this
        if (typeElement.receiver == null) return this
        return add(ConeAttributes.WithExtensionFunctionType)
    }

    private fun ConeAttributes.withContextParametersFunctionTypeIfNeeded(typeElement: KtTypeElement): ConeAttributes {
        if (typeElement !is KtFunctionType) return this
        val contextParametersCount = typeElement.contextParameterList?.contextParameters?.size ?: 0
        if (contextParametersCount <= 0) return this

        return add(CompilerConeAttributes.ContextFunctionTypeParams(contextParametersCount))
    }

    private fun simpleTypeOrError(typeReference: KtTypeReference, attributes: ConeAttributes): ConeRigidType =
        simpleType(typeReference, attributes) ?: ConeErrorType(ConeSimpleDiagnostic("?!id:0", DiagnosticKind.DeserializationError))

    private fun KtFunctionType.isSuspend(): Boolean {
        // `suspend` may sit on the enclosing type reference or on any nullable type in between, and each of them may
        // carry more than one modifier list, so all of them have to be examined.
        val parent = parent
        requireWithAttachment(
            condition = parent is KtModifierListOwnerStub<*>,
            message = { "Expected parent of ${KtTypeElement::class.simpleName} to have type ${KtModifierListOwnerStub::class.simpleName}, but actual ${parent?.let { it::class.simpleName }}" }
        ) {
            withPsiEntry("parent", parent)
        }

        return parent.allModifierLists.any { it.hasSuspendModifier() }
    }

    private fun typeSymbol(typeReference: KtTypeReference): ConeClassifierLookupTag? {
        val typeElement = typeReference.typeElement?.unwrapNullability()
        if (typeElement is KtFunctionType) {
            val arity = typeElement.totalParameterCount
            val isSuspend = typeElement.isSuspend()
            val functionClassId = when {
                isSuspend -> StandardNames.getSuspendFunctionClassId(arity)

                /*
                 * Since 2.1 any `@Composable FunctionN` type is serialized to metadata as `ComposableFunctionN`, which is consistent with
                 * how composable functions are treated in sources (with compose plugin enabled). But there are old libraries compiled
                 * with 2.0 or less, which still have `@Composable FunctionN` types. To handle such libraries in the CLI compiler plugins
                 * are passed to the library session so they could be applied to deserialized classes.
                 * But it's impossible to do the same in the IDE, because there libraries don't know anything about source modules they
                 * will be used in. So to work around this issue this conversion for Composable functions is hardcoded
                 */
                typeReference.annotationEntries.any {
                    StubBasedAnnotationDeserializer.getAnnotationClassId(it) == composableClassId
                } -> getComposableFunctionClassId(arity)

                else -> StandardNames.getFunctionClassId(arity)
            }
            return functionClassId.toLookupTag()
        }
        if (typeElement is KtIntersectionType) {
            val leftTypeRef = typeElement.getLeftTypeRef() ?: return null
            //T&Any
            return typeSymbol(leftTypeRef)
        }
        val type = typeElement as KtUserType
        return if (type.isTypeParameterType()) {
            typeParameterSymbol(type.referencedName!!)
        } else {
            type.classId().toLookupTag()
        }
    }

    private fun getComposableFunctionClassId(arity: Int): ClassId {
        val name = Name.identifier("$composableFunctionPrefix$arity")
        return ClassId(internalComposePackageFqName, name)
    }

    private fun typeArgument(
        type: ConeKotlinType,
        projectionKind: KtProjectionKind
    ): ConeTypeProjection {
        val variance = when (projectionKind) {
            KtProjectionKind.IN -> Variance.IN_VARIANCE
            KtProjectionKind.OUT -> Variance.OUT_VARIANCE
            KtProjectionKind.NONE -> Variance.INVARIANT
            KtProjectionKind.STAR -> throw AssertionError("* should not be here")
        }
        return type.toTypeProjection(variance)
    }

    companion object {
        private val internalComposePackageFqName = FqName("androidx.compose.runtime.internal")
        private val composableClassId = ClassId(
            FqName("androidx.compose.runtime"),
            Name.identifier("Composable"),
        )
        private val composableFunctionPrefix = "ComposableFunction"
    }
}

/**
 * Retrieves classId from [KtUserType] for compiled code only.
 *
 * It relies on [org.jetbrains.kotlin.psi.stubs.impl.KotlinNameReferenceExpressionStubImpl.kind],
 * which is set during cls analysis only.
 */
internal fun KtUserType.classId(): ClassId {
    val packageFragments = mutableListOf<String>()
    val classFragments = mutableListOf<String>()

    fun collectFragments(type: KtUserType) {
        type.qualifier?.let(::collectFragments)

        val referenceExpression = type.referenceExpression as? KtNameReferenceExpression
        if (referenceExpression != null) {
            val referencedName = referenceExpression.getReferencedName()
            val referenceExpressionStub: KotlinNameReferenceExpressionStubImpl = referenceExpression.compiledStub
            if (referenceExpressionStub.kind == KotlinNameReferenceKind.CLASS) {
                classFragments.add(referencedName)
            } else {
                packageFragments.add(referencedName)
            }
        }
    }
    collectFragments(this)
    return ClassId(
        FqName.fromSegments(packageFragments),
        FqName.fromSegments(classFragments),
        isLocal = false
    )
}

/**
 * Whether [this] compiled type is a type parameter type.
 */
private fun KtUserType.isTypeParameterType(): Boolean {
    val referenceExpression = referenceExpression as? KtNameReferenceExpression ?: return false
    val referenceExpressionStub: KotlinNameReferenceExpressionStubImpl = referenceExpression.compiledStub
    return referenceExpressionStub.kind == KotlinNameReferenceKind.TYPE_PARAMETER
}

/**
 * Maps type arguments of [this] type element in the order of the arguments of the [ConeClassLikeType] which
 * [StubBasedFirTypeDeserializer] builds for it, or returns `null` if the element has no type arguments of its own (e.g., `T & Any`).
 *
 * [transform] receives the type reference of an argument (`null` for a star projection) and its projection kind.
 */
private inline fun <R> KtTypeElement.mapTypeArguments(
    transform: (typeReference: KtTypeReference?, projectionKind: KtProjectionKind) -> R,
): List<R>? = when (this) {
    is KtUserType -> buildList {
        // The type for Outer<T>.Inner<S> needs to have type args <S, T>
        var current: KtUserType? = this@mapTypeArguments
        while (current != null) {
            current.typeArguments.forEach { add(transform(it.typeReference, it.projectionKind)) }
            current = current.qualifier
        }
    }

    is KtFunctionType -> buildList {
        contextParameterList?.contextParameters?.forEach { add(transform(it.typeReference, KtProjectionKind.NONE)) }
        receiver?.let { add(transform(it.typeReference, KtProjectionKind.NONE)) }
        parameters.forEach { add(transform(it.typeReference, KtProjectionKind.NONE)) }
        add(transform(returnTypeReference, KtProjectionKind.NONE))
    }

    else -> null
}

/**
 * Returns the part of [this] type which corresponds to [nestedTypeReference], a type reference nested in [typeReference],
 * or `null` if there is no such part.
 *
 * [this] type has to be deserialized from [typeReference] by [StubBasedFirTypeDeserializer], as the type arguments are matched
 * with the PSI by [mapTypeArguments].
 */
internal fun ConeKotlinType.findNestedType(typeReference: KtTypeReference, nestedTypeReference: KtTypeReference): ConeKotlinType? {
    if (typeReference === nestedTypeReference) return this

    val path = nestedTypeReference.parentsWithSelf
        .takeWhile { it !== typeReference }
        .filterIsInstance<KtTypeReference>()
        .toSet()

    return findNestedType(typeReference, nestedTypeReference, path)
}

private fun ConeKotlinType.findNestedType(
    typeReference: KtTypeReference,
    nestedTypeReference: KtTypeReference,
    path: Set<KtTypeReference>,
): ConeKotlinType? {
    if (typeReference === nestedTypeReference) return this

    // The PSI of a flexible type represents its lower bound
    val type = lowerBoundIfFlexible()
    val typeElement = typeReference.typeElement?.unwrapNullability() ?: return null

    // `T & Any` is deserialized as a definitely non-nullable type, which has no part for `Any`
    if (typeElement is KtIntersectionType) {
        val leftTypeReference = typeElement.getLeftTypeRef()?.takeIf { it in path } ?: return null
        val originalType = (type as? ConeDefinitelyNotNullType)?.original ?: type
        return originalType.findNestedType(leftTypeReference, nestedTypeReference, path)
    }

    // The components of a compiled union type correspond to the component type references, as `deserializeUnionType` builds them
    if (typeElement is KtUnionType) {
        val unionType = type as? ConeUnionType ?: return null
        val componentTypes = unionType.components.toList()
        val componentTypeReferences = typeElement.types
        if (componentTypes.size != componentTypeReferences.size) return null

        val index = componentTypeReferences.indexOfFirst { it in path }
        if (index == -1) return null

        return componentTypes[index].findNestedType(componentTypeReferences[index], nestedTypeReference, path)
    }

    val argumentTypeReferences = typeElement.mapTypeArguments { argumentTypeReference, _ -> argumentTypeReference } ?: return null

    val typeArguments = (type as? ConeClassLikeType)?.typeArguments ?: return null
    if (typeArguments.size != argumentTypeReferences.size) return null

    val index = argumentTypeReferences.indexOfFirst { it != null && it in path }
    if (index == -1) return null

    val argumentType = typeArguments[index].type ?: return null
    return argumentType.findNestedType(argumentTypeReferences[index]!!, nestedTypeReference, path)
}
