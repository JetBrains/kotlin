/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.decompiler.stub

import com.intellij.openapi.progress.ProgressManager
import com.intellij.psi.PsiElement
import com.intellij.psi.stubs.StubElement
import com.intellij.util.io.StringRef
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.analysis.decompiler.stub.flags.propertyFlagsToTranslate
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.builtins.isBuiltinFunctionClass
import org.jetbrains.kotlin.constant.ConstantValue
import org.jetbrains.kotlin.constant.StringValue
import org.jetbrains.kotlin.descriptors.annotations.AnnotationUseSiteTarget
import org.jetbrains.kotlin.lexer.KtModifierKeywordToken
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.library.metadata.KlibMetadataProtoBuf
import org.jetbrains.kotlin.metadata.ProtoBuf
import org.jetbrains.kotlin.metadata.ProtoBuf.Type
import org.jetbrains.kotlin.metadata.ProtoBuf.Type.Argument.Projection
import org.jetbrains.kotlin.metadata.ProtoBuf.TypeParameter.Variance
import org.jetbrains.kotlin.metadata.deserialization.*
import org.jetbrains.kotlin.metadata.jvm.JvmProtoBuf
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.protobuf.MessageLite
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.psi.stubs.KotlinUserTypeStub
import org.jetbrains.kotlin.psi.stubs.impl.*
import org.jetbrains.kotlin.serialization.deserialization.*
import org.jetbrains.kotlin.utils.doNothing

// TODO: see DescriptorRendererOptions.excludedTypeAnnotationClasses for decompiler
private val ANNOTATIONS_NOT_LOADED_FOR_TYPES = setOf(StandardNames.FqNames.parameterName)
private val CONTEXT_FUNCTION_TYPE_PARAMS_ARGUMENT_NAME = Name.identifier("count")
private val CONTINUATION_FQ_NAMES = setOf(
    StandardNames.CONTINUATION_INTERFACE_FQ_NAME,
    FqName("kotlin.coroutines.experimental.Continuation"),
)

internal const val COMPILED_DEFAULT_PARAMETER_VALUE = "COMPILED_CODE"

internal class TypeClsStubBuilder(private val c: ClsStubBuilderContext) {
    fun createTypeReferenceStub(
        parent: StubElement<out PsiElement>,
        type: Type,
        additionalAnnotations: () -> List<AnnotationWithTarget> = { emptyList() },
        loadTypeAnnotations: (Type) -> List<AnnotationWithArgs> = { c.components.annotationLoader.loadTypeAnnotations(it, c.nameResolver) }
    ) {
        val typeReference = KotlinPlaceHolderStubImpl<KtTypeReference>(parent = parent, elementType = KtNodeTypes.TYPE_REFERENCE)

        val richErrors = type.richErrors(c.typeTable)
        if (richErrors.isNotEmpty()) {
            createUnionTypeStub(typeReference, type, richErrors, additionalAnnotations(), loadTypeAnnotations)
        } else {
            createTypeElementStubs(typeReference, type, additionalAnnotations(), loadTypeAnnotations, withFlexibleUpperBound = true)
        }
    }

    /**
     * A union type shares [type] with its primary type, so the primary type is built from [type] as if it had no [richErrors].
     * The annotations and the abbreviation of the union itself come from the union-specific fields of [type].
     *
     * A flexible [type] is a flexible type whose lower bound is the union, so its upper bound belongs to the union, not to the
     * primary type.
     */
    private fun createUnionTypeStub(
        typeReference: KotlinPlaceHolderStubImpl<KtTypeReference>,
        type: Type,
        richErrors: List<Type>,
        additionalAnnotations: List<AnnotationWithTarget>,
        loadTypeAnnotations: (Type) -> List<AnnotationWithArgs>,
    ) {
        val unionAnnotations = loadUnionTypeAnnotations(type).filterLoadedForTypes()
        val annotations = additionalAnnotations + unionAnnotations.map { AnnotationWithTarget(it, null) }
        createTypeAnnotationStubs(typeReference, annotations, typeModifiers = emptySet())

        val unionType = KotlinUnionTypeStubImpl(
            parent = typeReference,
            upperBound = createKotlinTypeBeanWithoutAnnotations(type.flexibleUpperBound(c.typeTable)),
            abbreviatedType = type.unionAbbreviatedType(c.typeTable)?.let(::createKotlinClassTypeBeanWithoutAnnotations),
        )

        val primaryTypeReference = KotlinPlaceHolderStubImpl<KtTypeReference>(parent = unionType, elementType = KtNodeTypes.TYPE_REFERENCE)
        createTypeElementStubs(
            primaryTypeReference,
            type,
            additionalAnnotations = emptyList(),
            loadTypeAnnotations,
            withFlexibleUpperBound = false,
        )

        for (richError in richErrors) {
            createTypeReferenceStub(unionType, richError)
        }
    }

    private fun loadUnionTypeAnnotations(type: Type): List<AnnotationWithArgs> =
        type.unionTypeAnnotationList.map { c.components.annotationLoader.loadAnnotation(it, c.nameResolver) }

    private fun List<AnnotationWithArgs>.filterLoadedForTypes(): List<AnnotationWithArgs> = filterNot {
        val isTopLevelClass = !it.classId.isNestedClass
        isTopLevelClass && it.classId.asSingleFqName() in ANNOTATIONS_NOT_LOADED_FOR_TYPES
    }

    private fun createTypeElementStubs(
        typeReference: KotlinPlaceHolderStubImpl<KtTypeReference>,
        type: Type,
        additionalAnnotations: List<AnnotationWithTarget>,
        loadTypeAnnotations: (Type) -> List<AnnotationWithArgs>,
        withFlexibleUpperBound: Boolean,
    ) {
        val annotations = loadTypeAnnotations(type).filterLoadedForTypes()
        val allAnnotations = additionalAnnotations + annotations.map { AnnotationWithTarget(it, null) }

        when {
            type.hasClassName() || type.hasTypeAliasName() ->
                createClassReferenceTypeStub(typeReference, type, allAnnotations, withFlexibleUpperBound)
            type.hasTypeParameter() -> createTypeParameterStub(
                typeReference, type, c.typeParameters[type.typeParameter], allAnnotations, withFlexibleUpperBound,
            )
            type.hasTypeParameterName() -> createTypeParameterStub(
                typeReference, type, c.nameResolver.getName(type.typeParameterName), allAnnotations, withFlexibleUpperBound,
            )
            else -> {
                doNothing()
            }
        }
    }

    private fun nullableTypeParent(parent: KotlinStubBaseImpl<*>, type: Type): KotlinStubBaseImpl<*> = if (type.nullable)
        KotlinPlaceHolderStubImpl<KtNullableType>(parent = parent, elementType = KtNodeTypes.NULLABLE_TYPE)
    else
        parent

    private fun createTypeParameterStub(
        parent: KotlinStubBaseImpl<*>,
        type: Type,
        name: Name,
        annotations: List<AnnotationWithTarget>,
        withFlexibleUpperBound: Boolean,
    ) {
        createTypeAnnotationStubs(parent, type, annotations)
        val upperBoundType = if (withFlexibleUpperBound && type.hasFlexibleTypeCapabilitiesId()) {
            createKotlinTypeBeanWithoutAnnotations(type.flexibleUpperBound(c.typeTable)!!)
        } else null

        if (Flags.DEFINITELY_NOT_NULL_TYPE.get(type.flags)) {
            createDefinitelyNotNullTypeStub(parent, name, upperBoundType)
        } else {
            createTypeParameterNameStub(nullableTypeParent(parent, type), name, upperBoundType)
        }
    }

    private fun createDefinitelyNotNullTypeStub(parent: KotlinStubBaseImpl<*>, typeParameterName: Name, upperBoundType: KotlinTypeBean?) {
        val intersectionType = KotlinPlaceHolderStubImpl<KtIntersectionType>(parent = parent, elementType = KtNodeTypes.INTERSECTION_TYPE)
        val leftReference = KotlinPlaceHolderStubImpl<KtTypeReference>(parent = intersectionType, elementType = KtNodeTypes.TYPE_REFERENCE)
        createTypeParameterNameStub(leftReference, typeParameterName, upperBoundType)

        val rightReference = KotlinPlaceHolderStubImpl<KtTypeReference>(parent = intersectionType, elementType = KtNodeTypes.TYPE_REFERENCE)
        createStubForTypeName(StandardClassIds.Any, rightReference)
    }

    private fun createTypeParameterNameStub(parent: StubElement<out PsiElement>, name: Name, upperBoundType: KotlinTypeBean?) {
        val userType = KotlinUserTypeStubImpl(parent = parent, upperBound = upperBoundType, isRaw = false, abbreviatedType = null)
        KotlinNameReferenceExpressionStubImpl(
            parent = userType,
            referencedNameRef = name.ref(),
            kind = KotlinNameReferenceKind.TYPE_PARAMETER,
        )
    }

    private fun createClassReferenceTypeStub(
        parent: KotlinStubBaseImpl<*>,
        type: Type,
        annotations: List<AnnotationWithTarget>,
        withFlexibleUpperBound: Boolean,
    ) {
        if (type.hasFlexibleTypeCapabilitiesId()) {
            val id = c.nameResolver.getString(type.flexibleTypeCapabilitiesId)
            if (id == DYNAMIC_TYPE_DESERIALIZER_ID) {
                KotlinPlaceHolderStubImpl<KtDynamicType>(parent = nullableTypeParent(parent, type), elementType = KtNodeTypes.DYNAMIC_TYPE)
                return
            }
        }

        assert(type.hasClassName() || type.hasTypeAliasName()) {
            "Class reference stub must have either class or type alias name"
        }

        val classId = c.nameResolver.getClassId(if (type.hasClassName()) type.className else type.typeAliasName)
        val abbreviatedType = type.abbreviatedType(c.typeTable)?.let(::createKotlinClassTypeBeanWithoutAnnotations)

        val shouldBuildAsFunctionType = isBuiltinFunctionClass(classId) && type.argumentList.none { it.projection == Projection.STAR }
        if (shouldBuildAsFunctionType) {
            val [extensionAnnotations, notExtensionAnnotations] = annotations.partition {
                it.annotationWithArgs.classId.asSingleFqName() == StandardNames.FqNames.extensionFunctionType
            }

            val [contextAnnotations, otherAnnotations] = notExtensionAnnotations.partition {
                it.annotationWithArgs.classId.asSingleFqName() == StandardNames.FqNames.contextFunctionTypeParams
            }

            val isExtension = extensionAnnotations.isNotEmpty()
            val isSuspend = Flags.SUSPEND_TYPE.get(type.flags)

            val nullableWrapper = if (isSuspend) {
                val wrapper = nullableTypeParent(parent, type)
                createTypeAnnotationStubs(wrapper, type, otherAnnotations)
                wrapper
            } else {
                createTypeAnnotationStubs(parent, type, otherAnnotations)
                nullableTypeParent(parent, type)
            }

            val numContextParameters = if (contextAnnotations.isEmpty()) {
                0
            } else {
                contextAnnotations.first().annotationWithArgs.args[CONTEXT_FUNCTION_TYPE_PARAMS_ARGUMENT_NAME]?.value as? Int
                    ?: error("Error: can't get type parameter count from ${StandardNames.FqNames.contextFunctionTypeParams}")
            }
            createFunctionTypeStub(nullableWrapper, type, isExtension, isSuspend, numContextParameters, abbreviatedType)

            return
        }

        // A function type can't have star-projected parameters, so a suspend one is written as its `SuspendFunctionN` type,
        // like its bean
        val isSuspendFunctionType = Flags.SUSPEND_TYPE.get(type.flags) && isBuiltinFunctionClass(classId)
        val [typeClassId, typeArguments] = if (isSuspendFunctionType) {
            val arguments = suspendFunctionTypeArguments(type)
            StandardNames.getSuspendFunctionClassId(arguments.size - 1) to arguments
        } else {
            classId to type.argumentList
        }

        val typeModifiers = if (isSuspendFunctionType) emptySet() else getTypeModifiersAsWritten(type)
        createTypeAnnotationStubs(parent, annotations, typeModifiers)

        val outerTypeChain = generateSequence(type) { it.outerType(c.typeTable) }.toList()

        createStubForTypeName(
            typeClassId,
            nullableTypeParent(parent, type),
            abbreviatedType = abbreviatedType,
            upperBoundFun = { level ->
                when {
                    level != 0 -> createKotlinTypeBeanWithoutAnnotations(outerTypeChain.getOrNull(level)?.flexibleUpperBound(c.typeTable))
                    withFlexibleUpperBound -> createKotlinTypeBeanWithoutAnnotations(type.flexibleUpperBound(c.typeTable))
                    else -> null
                }
            },
            isRaw = withFlexibleUpperBound && type.isRaw,
            bindTypeArguments = { userTypeStub, index ->
                val arguments = if (index == 0) typeArguments else outerTypeChain.getOrNull(index)?.argumentList
                arguments?.let { createTypeArgumentListStub(userTypeStub, it) }
            },
        )
    }

    /**
     * Whether [this] type is a raw flexible type.
     * Only the JVM metadata marks raw types, and it marks their upper bounds as well, which are not flexible types themselves.
     */
    private val Type.isRaw: Boolean
        get() = hasFlexibleTypeCapabilitiesId() && hasExtension(JvmProtoBuf.isRaw)

    /**
     * Creates a bean of [type] with its own type annotations.
     */
    fun createKotlinTypeBean(type: Type?): KotlinTypeBean? = type?.let { createKotlinTypeBean(it, loadTypeAnnotationBeans(it)) }

    /**
     * Creates a bean of [type] without annotations, for the upper bound of a flexible type and for an abbreviation, which get
     * the annotations of the lower bound and of the expanded type, as in `FirTypeDeserializer`.
     */
    private fun createKotlinTypeBeanWithoutAnnotations(type: Type?): KotlinTypeBean? = type?.let { createKotlinTypeBean(it, emptyList()) }

    private fun createKotlinClassTypeBeanWithoutAnnotations(type: Type): KotlinClassTypeBean = createKotlinClassTypeBean(type, emptyList())

    private fun createKotlinTypeBean(type: Type, annotations: List<KotlinAnnotationBean>): KotlinTypeBean {
        val lowerBound = createRigidTypeBean(type, annotations)
        val upperBound = createKotlinTypeBeanWithoutAnnotations(type.flexibleUpperBound(c.typeTable)) ?: return lowerBound
        return KotlinFlexibleTypeBean(lowerBound, upperBound, isRaw = type.isRaw)
    }

    private fun loadTypeAnnotationBeans(type: Type): List<KotlinAnnotationBean> =
        c.components.annotationLoader.loadTypeAnnotations(type, c.nameResolver).toAnnotationBeans()

    private fun List<AnnotationWithArgs>.toAnnotationBeans(): List<KotlinAnnotationBean> = map { KotlinAnnotationBean(it.classId, it.args) }

    /**
     * Like a union type stub, a union type bean shares [type] with its primary type, which gets [annotations].
     */
    private fun createRigidTypeBean(type: Type, annotations: List<KotlinAnnotationBean>): KotlinRigidTypeBean {
        val primaryType = createRigidNonUnionTypeBean(type, annotations)
        val richErrors = type.richErrors(c.typeTable)
        if (richErrors.isEmpty()) return primaryType

        return KotlinUnionTypeBean(
            primaryType = primaryType,
            errorTypes = richErrors.map { requireNotNull(createKotlinTypeBean(it)) },
            abbreviatedType = type.unionAbbreviatedType(c.typeTable)?.let(::createKotlinClassTypeBeanWithoutAnnotations),
            annotations = loadUnionTypeAnnotations(type).toAnnotationBeans(),
        )
    }

    private fun createRigidNonUnionTypeBean(type: Type, annotations: List<KotlinAnnotationBean>): KotlinRigidTypeBean {
        val definitelyNotNull = Flags.DEFINITELY_NOT_NULL_TYPE.get(type.flags)
        return when {
            type.hasTypeParameter() ->
                KotlinTypeParameterTypeBean(
                    c.typeParameters[type.typeParameter].asString(),
                    type.nullable,
                    definitelyNotNull,
                    annotations,
                )
            type.hasTypeParameterName() ->
                KotlinTypeParameterTypeBean(
                    c.nameResolver.getString(type.typeParameterName),
                    type.nullable,
                    definitelyNotNull,
                    annotations,
                )
            else -> createKotlinClassTypeBean(type, annotations)
        }
    }

    private fun createKotlinClassTypeBean(type: Type, annotations: List<KotlinAnnotationBean>): KotlinClassTypeBean {
        val classId = c.nameResolver.getClassId(if (type.hasClassName()) type.className else type.typeAliasName)
        val abbreviatedType = type.abbreviatedType(c.typeTable)?.let(::createKotlinClassTypeBeanWithoutAnnotations)

        if (Flags.SUSPEND_TYPE.get(type.flags) && isBuiltinFunctionClass(classId)) {
            return createSuspendFunctionTypeBean(type, abbreviatedType, annotations)
        }

        // The arguments of an inner type are followed by the ones of its outer types, as in `FirTypeDeserializer`
        val arguments = generateSequence(type) { it.outerType(c.typeTable) }
            .flatMap { it.argumentList }
            .map(::createTypeArgumentBean)
            .toList()
        return KotlinClassTypeBean(classId, arguments, type.nullable, abbreviatedType, annotations)
    }

    /**
     * Metadata keeps a suspend function type as its `FunctionN` type, whose last parameter is a `Continuation` of the return type.
     * Like the stub of a suspend function type, the bean is the `SuspendFunctionN` type without that parameter.
     */
    private fun createSuspendFunctionTypeBean(
        type: Type,
        abbreviatedType: KotlinClassTypeBean?,
        annotations: List<KotlinAnnotationBean>,
    ): KotlinClassTypeBean {
        val arguments = suspendFunctionTypeArguments(type)
        return KotlinClassTypeBean(
            classId = StandardNames.getSuspendFunctionClassId(arguments.size - 1),
            arguments = arguments.map(::createTypeArgumentBean),
            nullable = type.nullable,
            abbreviatedType = abbreviatedType,
            annotations = annotations,
        )
    }

    /**
     * Returns the type arguments of the `SuspendFunctionN` type of the suspend function [type]: its parameters and its return type,
     * without the `Continuation` parameter of its metadata `FunctionN` type.
     */
    private fun suspendFunctionTypeArguments(type: Type): List<Type.Argument> {
        val arguments = type.argumentList
        val continuationType = arguments.getOrNull(arguments.size - 2)?.type(c.typeTable)?.takeIf { it.isContinuationType() }
        val parameters = arguments.dropLast(if (continuationType != null) 2 else 1)
        val returnType = continuationType?.getArgument(0) ?: arguments.last()
        return parameters + returnType
    }

    private fun Type.isContinuationType(): Boolean = hasClassName() && argumentCount == 1 &&
            c.nameResolver.getClassId(className).asSingleFqName() in CONTINUATION_FQ_NAMES

    private fun createTypeArgumentBean(argument: Type.Argument): KotlinTypeArgumentBean {
        val kind = argument.projection.toProjectionKind()
        return KotlinTypeArgumentBean(
            kind,
            if (kind == KtProjectionKind.STAR) null else createKotlinTypeBean(argument.type(c.typeTable))
        )
    }

    private fun createTypeAnnotationStubs(parent: KotlinStubBaseImpl<*>, type: Type, annotations: List<AnnotationWithTarget>) {
        createTypeAnnotationStubs(parent, annotations, getTypeModifiersAsWritten(type))
    }

    private fun createTypeAnnotationStubs(
        parent: KotlinStubBaseImpl<*>,
        annotations: List<AnnotationWithTarget>,
        typeModifiers: Set<KtModifierKeywordToken>,
    ) {
        if (annotations.isEmpty() && typeModifiers.isEmpty()) return
        val typeModifiersMask = ModifierMaskUtils.computeMask { it in typeModifiers }
        val modifiersList = KotlinModifierListStubImpl(parent = parent, mask = typeModifiersMask)
        createTargetedAnnotationStubs(annotations, modifiersList)
    }

    private fun getTypeModifiersAsWritten(type: Type): Set<KtModifierKeywordToken> {
        if (!type.hasClassName() && !type.hasTypeAliasName()) return emptySet()

        val result = hashSetOf<KtModifierKeywordToken>()

        if (Flags.SUSPEND_TYPE.get(type.flags)) {
            result.add(KtTokens.SUSPEND_KEYWORD)
        }

        return result
    }

    private fun createTypeArgumentListStub(typeStub: KotlinUserTypeStub, typeArgumentProtoList: List<Type.Argument>) {
        if (typeArgumentProtoList.isEmpty()) {
            return
        }
        val typeArgumentsListStub = KotlinPlaceHolderStubImpl<KtTypeArgumentList>(
            parent = typeStub,
            elementType = KtNodeTypes.TYPE_ARGUMENT_LIST,
        )
        typeArgumentProtoList.forEach { typeArgumentProto ->
            val projectionKind = typeArgumentProto.projection.toProjectionKind()
            val typeProjection = KotlinTypeProjectionStubImpl(
                parent = typeArgumentsListStub,
                projectionKindOrdinal = projectionKind.ordinal,
            )
            if (projectionKind != KtProjectionKind.STAR) {
                val modifierKeywordToken = projectionKind.token as? KtModifierKeywordToken
                createModifierListStub(
                    typeProjection,
                    listOfNotNull(modifierKeywordToken),
                    ProtoBuf.ReturnValueStatus.UNSPECIFIED,
                )

                createTypeReferenceStub(typeProjection, typeArgumentProto.type(c.typeTable)!!)
            }
        }
    }

    private fun Projection.toProjectionKind() = when (this) {
        Projection.IN -> KtProjectionKind.IN
        Projection.OUT -> KtProjectionKind.OUT
        Projection.INV -> KtProjectionKind.NONE
        Projection.STAR -> KtProjectionKind.STAR
    }

    private fun createFunctionTypeStub(
        parent: StubElement<*>,
        type: Type,
        isExtensionFunctionType: Boolean,
        isSuspend: Boolean,
        numContextParameters: Int,
        abbreviatedType: KotlinClassTypeBean?,
    ) {
        val typeArgumentList = type.argumentList
        val functionType = KotlinFunctionTypeStubImpl(
            parent = parent,
            abbreviatedType = abbreviatedType
        )

        var processedTypes = 0

        if (numContextParameters != 0) {
            createContextParameterStubsWithoutNames(
                parent = functionType,
                contextParameterTypes = typeArgumentList
                    .subList(fromIndex = 0, toIndex = numContextParameters)
                    .map { it.type(c.typeTable)!! },
            )
            processedTypes += numContextParameters
        }

        if (isExtensionFunctionType) {
            val functionTypeReceiverStub =
                KotlinPlaceHolderStubImpl<KtFunctionTypeReceiver>(parent = functionType, elementType = KtNodeTypes.FUNCTION_TYPE_RECEIVER)
            val receiverTypeProto = typeArgumentList[processedTypes].type(c.typeTable)!!
            createTypeReferenceStub(functionTypeReceiverStub, receiverTypeProto)
            processedTypes++
        }

        val parameterList = KotlinPlaceHolderStubImpl<KtParameterList>(
            parent = functionType,
            elementType = KtNodeTypes.VALUE_PARAMETER_LIST,
        )
        val typeArgumentsWithoutReceiverAndReturnType = typeArgumentList.subList(processedTypes, typeArgumentList.size - 1)
        var suspendParameterType: Type? = null

        for ([index, argument] in typeArgumentsWithoutReceiverAndReturnType.withIndex()) {
            val parameterType = argument.type(c.typeTable)!!
            if (isSuspend && index == typeArgumentsWithoutReceiverAndReturnType.size - 1) {
                if (parameterType.hasClassName() && parameterType.argumentCount == 1) {
                    val classId = c.nameResolver.getClassId(parameterType.className)
                    val fqName = classId.asSingleFqName()
                    assert(
                        fqName == FqName("kotlin.coroutines.Continuation") ||
                                fqName == FqName("kotlin.coroutines.experimental.Continuation")
                    ) {
                        "Last parameter type of suspend function must be Continuation, but it is $fqName"
                    }
                    suspendParameterType = parameterType
                    continue
                }
            }
            val annotations = c.components.annotationLoader.loadTypeAnnotations(parameterType, c.nameResolver)

            fun getFunctionTypeParameterName(annotations: List<AnnotationWithArgs>): String? {
                for (annotationWithArgs in annotations) {
                    if (annotationWithArgs.classId.asSingleFqName() == StandardNames.FqNames.parameterName) {
                        return (annotationWithArgs.args.values.firstOrNull() as? StringValue)?.value
                    }
                }
                return null
            }

            val parameter = KotlinParameterStubImpl(
                parameterList,
                fqNameRef = null,
                name = null,
                isMutable = false,
                hasValOrVar = false,
                hasDefaultValue = false,
                // The name of a union type parameter is an annotation of the union, not of its primary type
                functionTypeParameterName = getFunctionTypeParameterName(annotations)
                    ?: getFunctionTypeParameterName(loadUnionTypeAnnotations(parameterType)),
                equalityBoundType = null,
                kdocText = null,
                constantInitializer = null,
                versionRequirements = null,
            )

            createTypeReferenceStub(parameter, parameterType, loadTypeAnnotations = { annotations })
        }


        if (suspendParameterType == null) {
            val returnType = typeArgumentList.last().type(c.typeTable)!!
            createTypeReferenceStub(functionType, returnType)
        } else {
            val returnType = suspendParameterType.getArgument(0)

            // This is possible in the case of a type alias with a star projection as a type argument
            // typealias MyAlias <T> = suspend () -> T
            // val usage: MyAlias<*>
            if (returnType.projection == Projection.STAR) {
                KotlinPlaceHolderStubImpl<KtTypeReference>(parent = functionType, elementType = KtNodeTypes.TYPE_REFERENCE).apply {
                    KotlinPlaceHolderStubImpl<KtNullableType>(parent = this, elementType = KtNodeTypes.NULLABLE_TYPE).apply {
                        createStubForTypeName(StandardClassIds.Any, this)
                    }
                }
            } else {
                val continuationArgumentType = returnType.type(c.typeTable)!!
                createTypeReferenceStub(functionType, continuationArgumentType)
            }
        }
    }

    fun createValueParameterListStub(
        parent: StubElement<out PsiElement>,
        callableProto: MessageLite,
        parameters: List<ProtoBuf.ValueParameter>,
        container: ProtoContainer,
        callableKind: AnnotatedCallableKind = callableProto.annotatedCallableKind,
        foldedProperties: Map<Name, ProtoBuf.Property> = emptyMap(),
    ) {
        val parameterListStub = KotlinPlaceHolderStubImpl<KtParameterList>(parent = parent, elementType = KtNodeTypes.VALUE_PARAMETER_LIST)
        createValueParameterStubs(
            parameters,
            parameterListStub,
            container,
            callableProto,
            callableKind,
            isContextParameter = false,
            foldedProperties = foldedProperties,
        )
    }

    fun createValueParameterStubs(
        parameters: List<ProtoBuf.ValueParameter>,
        parameterParent: StubElement<out PsiElement>,
        container: ProtoContainer,
        callableProto: MessageLite,
        callableKind: AnnotatedCallableKind,
        isContextParameter: Boolean,
        foldedProperties: Map<Name, ProtoBuf.Property> = emptyMap(),
    ) {
        for ([index, valueParameterProto] in parameters.withIndex()) {
            ProgressManager.checkCanceled()

            val parameterName = computeParameterName(c.nameResolver.getName(valueParameterProto.name))
            val foldedProperty = foldedProperties[parameterName]
            val hasDefaultValue = Flags.DECLARES_DEFAULT_VALUE.get(valueParameterProto.flags)
            val foldedInitializer = foldedProperty?.let { loadDefaultValue(valueParameterProto, container, it) }
            val isVar = foldedProperty != null && Flags.IS_VAR.get(foldedProperty.flags)
            val parameterStub = KotlinParameterStubImpl(
                parameterParent,
                name = parameterName.ref(),
                fqNameRef = foldedProperty?.let { c.containerFqName.child(parameterName).ref() },
                hasDefaultValue = hasDefaultValue,
                hasValOrVar = foldedProperty != null,
                isMutable = isVar,
                functionTypeParameterName = null,
                equalityBoundType = createKotlinTypeBean(valueParameterProto.equalityBoundType(c.typeTable)),
                kdocText = foldedProperty?.getExtensionOrNull(KlibMetadataProtoBuf.propertyKdoc),
                constantInitializer = foldedInitializer,
                versionRequirements = foldedProperty?.let(c::loadVersionRequirements),
            )

            val varargElementType = valueParameterProto.varargElementType(c.typeTable)
            val typeProto = varargElementType ?: valueParameterProto.type(c.typeTable)
            val modifiers = arrayListOf<KtModifierKeywordToken>()

            if (varargElementType != null) {
                modifiers.add(KtTokens.VARARG_KEYWORD)
            }
            if (Flags.IS_CROSSINLINE.get(valueParameterProto.flags)) {
                modifiers.add(KtTokens.CROSSINLINE_KEYWORD)
            }
            if (Flags.IS_NOINLINE.get(valueParameterProto.flags)) {
                modifiers.add(KtTokens.NOINLINE_KEYWORD)
            }

            if (foldedProperty != null) {
                val propertyFlags = foldedProperty.flags
                val flagsToTranslate = propertyFlagsToTranslate(
                    isVar = isVar,
                    isTopLevel = false,
                    isConst = false,
                )

                for (flagsToModifiers in flagsToTranslate) {
                    flagsToModifiers.getModifiers(propertyFlags)?.let(modifiers::add)
                }
            }

            val modifierList = createModifierListStub(
                parameterStub,
                modifiers,
                foldedProperty?.let { Flags.RETURN_VALUE_STATUS_PROPERTY.get(it.flags) } ?: ProtoBuf.ReturnValueStatus.UNSPECIFIED,
            )

            val parameterAnnotations = if (isContextParameter) {
                c.components.annotationLoader.loadContextParameterAnnotations(
                    container = container,
                    callableProto = callableProto,
                    kind = callableKind,
                    parameterIndex = index,
                    proto = valueParameterProto,
                )
            } else {
                c.components.annotationLoader.loadValueParameterAnnotations(
                    container = container,
                    callableProto = callableProto,
                    kind = callableKind,
                    parameterIndex = index,
                    proto = valueParameterProto,
                )
            }

            val annotations = if (foldedProperty == null) {
                parameterAnnotations.map { AnnotationWithTarget(it, target = null) }
            } else {
                // A folded parameter carries the annotations of both declarations, so every one of them has to name its target
                parameterAnnotations.map { AnnotationWithTarget(it, AnnotationUseSiteTarget.CONSTRUCTOR_PARAMETER) } +
                        loadFoldedPropertyAnnotations(container, foldedProperty)
            }

            if (annotations.isNotEmpty()) {
                createTargetedAnnotationStubs(annotations, modifierList ?: createEmptyModifierListStub(parameterStub))
            }

            createTypeReferenceStub(parameterStub, typeProto)
            if (hasDefaultValue) {
                // The property of a folded parameter is initialized with the very value the parameter defaults to
                if (foldedInitializer != null && foldedInitializer.isRepresentableAsStub()) {
                    createValueStub(parameterStub, foldedInitializer, containerClassId = (container as? ProtoContainer.Class)?.classId)
                } else {
                    KotlinNameReferenceExpressionStubImpl(
                        parent = parameterStub,
                        referencedNameRef = StringRef.fromString(COMPILED_DEFAULT_PARAMETER_VALUE),
                        kind = KotlinNameReferenceKind.UNKNOWN,
                    )
                }
            }
        }
    }

    fun createTypeParameterListStub(
        parent: StubElement<out PsiElement>,
        typeParameterProtoList: List<ProtoBuf.TypeParameter>
    ): List<Pair<Name, Type>> {
        if (typeParameterProtoList.isEmpty()) return listOf()

        val typeParameterListStub = KotlinPlaceHolderStubImpl<KtTypeParameterList>(
            parent = parent,
            elementType = KtNodeTypes.TYPE_PARAMETER_LIST,
        )
        val protosForTypeConstraintList = arrayListOf<Pair<Name, Type>>()
        for (proto in typeParameterProtoList) {
            ProgressManager.checkCanceled()

            val name = c.nameResolver.getName(proto.name)
            val typeParameterStub = KotlinTypeParameterStubImpl(
                typeParameterListStub,
                name = name.ref(),
            )

            createTypeParameterModifierListStub(typeParameterStub, proto)
            val upperBoundProtos = proto.upperBounds(c.typeTable)
            if (upperBoundProtos.isNotEmpty()) {
                val upperBound = upperBoundProtos.first()
                // A default bound is written only if it is explicit, which it is if more bounds follow it or it is annotated
                if (!upperBound.isDefaultUpperBound() || upperBoundProtos.size > 1) {
                    createTypeReferenceStub(typeParameterStub, upperBound)
                }
                protosForTypeConstraintList.addAll(upperBoundProtos.drop(1).map { Pair(name, it) })
            }
        }
        return protosForTypeConstraintList
    }

    fun createTypeConstraintListStub(
        parent: StubElement<out PsiElement>,
        protosForTypeConstraintList: List<Pair<Name, Type>>
    ) {
        if (protosForTypeConstraintList.isEmpty()) {
            return
        }
        val typeConstraintListStub = KotlinPlaceHolderStubImpl<KtTypeConstraintList>(
            parent = parent,
            elementType = KtNodeTypes.TYPE_CONSTRAINT_LIST,
        )
        for ([name, type] in protosForTypeConstraintList) {
            ProgressManager.checkCanceled()

            val typeConstraintStub = KotlinPlaceHolderStubImpl<KtTypeConstraint>(
                parent = typeConstraintListStub,
                elementType = KtNodeTypes.TYPE_CONSTRAINT,
            )
            KotlinNameReferenceExpressionStubImpl(
                parent = typeConstraintStub,
                referencedNameRef = name.ref(),
                kind = KotlinNameReferenceKind.TYPE_PARAMETER,
            )

            createTypeReferenceStub(typeConstraintStub, type)
        }
    }

    private fun createTypeParameterModifierListStub(
        typeParameterStub: KotlinTypeParameterStubImpl,
        typeParameterProto: ProtoBuf.TypeParameter
    ) {
        val modifiers = ArrayList<KtModifierKeywordToken>()
        when (typeParameterProto.variance) {
            Variance.IN -> modifiers.add(KtTokens.IN_KEYWORD)
            Variance.OUT -> modifiers.add(KtTokens.OUT_KEYWORD)
            Variance.INV -> { /* do nothing */
            }
            null -> { /* do nothing */
            }
        }
        if (typeParameterProto.reified) {
            modifiers.add(KtTokens.REIFIED_KEYWORD)
        }

        val modifierList = createModifierListStub(
            typeParameterStub,
            modifiers,
            ProtoBuf.ReturnValueStatus.UNSPECIFIED,
        )

        val annotations = c.components.annotationLoader.loadTypeParameterAnnotations(typeParameterProto, c.nameResolver)
        if (annotations.isNotEmpty()) {
            createAnnotationStubs(
                annotations,
                modifierList ?: createEmptyModifierListStub(typeParameterStub)
            )
        }
    }

    /**
     * The value the parameter of an annotation constructor defaults to.
     *
     * The metadata keeps it on the parameter since version 2.2 (KT-59526). An older library has it on the property
     * instead, and only when the value happens to be a compile-time constant, which is what the JVM backend writes
     * as the `AnnotationDefault` attribute of the accessor.
     */
    private fun loadDefaultValue(
        valueParameterProto: ProtoBuf.ValueParameter,
        container: ProtoContainer,
        foldedProperty: ProtoBuf.Property,
    ): ConstantValue<*>? {
        if (valueParameterProto.hasAnnotationParameterDefaultValue()) {
            return createConstantValue(valueParameterProto.annotationParameterDefaultValue, c.nameResolver)
        }

        return c.components.annotationLoader.loadPropertyInitializer(container, foldedProperty)
    }

    /**
     * The annotations of a folded property, each named after the declaration it was written on,
     * as a parameter has no member of its own to hold them.
     */
    private fun loadFoldedPropertyAnnotations(
        container: ProtoContainer,
        propertyProto: ProtoBuf.Property,
    ): List<AnnotationWithTarget> {
        val annotationLoader = c.components.annotationLoader
        return buildList {
            for ([kind, target] in FOLDED_PROPERTY_ANNOTATION_TARGETS) {
                annotationLoader.loadCallableAnnotations(container, propertyProto, kind).mapTo(this) {
                    AnnotationWithTarget(it, target)
                }
            }

            annotationLoader.loadPropertyBackingFieldAnnotations(container, propertyProto).mapTo(this) {
                AnnotationWithTarget(it, AnnotationUseSiteTarget.FIELD)
            }
        }
    }

    private fun Type.isDefaultUpperBound(): Boolean {
        return this.hasClassName() &&
                c.nameResolver.getClassId(className).let { StandardNames.FqNames.any == it.asSingleFqName().toUnsafe() } &&
                this.nullable &&
                richErrors(c.typeTable).isEmpty() &&
                c.components.annotationLoader.loadTypeAnnotations(this, c.nameResolver).isEmpty()
    }

    /**
     * Creates a context parameter list with a parameter without a name for each of the [contextParameterTypes].
     *
     * Used for the context parameters of function types, which never have names, and for legacy context receivers: those
     * of callables in old metadata without context parameters.
     */
    fun createContextParameterStubsWithoutNames(parent: StubElement<*>, contextParameterTypes: List<Type>) {
        if (contextParameterTypes.isEmpty()) return
        val contextParameterListStub = KotlinPlaceHolderStubImpl<KtContextParameterList>(
            parent = parent,
            elementType = KtNodeTypes.CONTEXT_PARAMETER_LIST,
        )

        for (contextParameterType in contextParameterTypes) {
            val contextParameterStub = KotlinParameterStubImpl(
                parent = contextParameterListStub,
                fqNameRef = null,
                name = null,
                isMutable = false,
                hasValOrVar = false,
                hasDefaultValue = false,
                functionTypeParameterName = null,
                equalityBoundType = null,
                kdocText = null,
                constantInitializer = null,
                versionRequirements = null,
            )

            createTypeReferenceStub(contextParameterStub, contextParameterType)
        }
    }
}

private val FOLDED_PROPERTY_ANNOTATION_TARGETS = listOf(
    AnnotatedCallableKind.PROPERTY to AnnotationUseSiteTarget.PROPERTY,
    AnnotatedCallableKind.PROPERTY_GETTER to AnnotationUseSiteTarget.PROPERTY_GETTER,
    AnnotatedCallableKind.PROPERTY_SETTER to AnnotationUseSiteTarget.PROPERTY_SETTER,
)
