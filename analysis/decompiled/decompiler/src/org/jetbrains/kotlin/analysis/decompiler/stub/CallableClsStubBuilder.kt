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
import org.jetbrains.kotlin.analysis.decompiler.stub.flags.*
import org.jetbrains.kotlin.descriptors.annotations.AnnotationUseSiteTarget
import org.jetbrains.kotlin.lexer.KtModifierKeywordToken
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.library.metadata.KlibMetadataProtoBuf
import org.jetbrains.kotlin.metadata.ProtoBuf
import org.jetbrains.kotlin.metadata.ProtoBuf.MemberKind
import org.jetbrains.kotlin.metadata.ProtoBuf.Modality
import org.jetbrains.kotlin.metadata.deserialization.*
import org.jetbrains.kotlin.metadata.jvm.JvmProtoBuf
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.protobuf.MessageLite
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.psi.stubs.impl.*
import org.jetbrains.kotlin.serialization.deserialization.AnnotatedCallableKind
import org.jetbrains.kotlin.serialization.deserialization.ProtoContainer
import org.jetbrains.kotlin.serialization.deserialization.getName
import org.jetbrains.kotlin.utils.addToStdlib.runIf

const val COMPILED_DEFAULT_INITIALIZER = "COMPILED_CODE"

fun createPackageDeclarationsStubs(
    parentStub: StubElement<out PsiElement>,
    outerContext: ClsStubBuilderContext,
    protoContainer: ProtoContainer.Package,
    packageProto: ProtoBuf.Package
) {
    createDeclarationsStubs(parentStub, outerContext, protoContainer, packageProto.functionList, packageProto.propertyList)
    createTypeAliasesStubs(parentStub, outerContext, protoContainer, packageProto.typeAliasList)
}

fun createDeclarationsStubs(
    parentStub: StubElement<out PsiElement>,
    outerContext: ClsStubBuilderContext,
    protoContainer: ProtoContainer,
    functionProtos: List<ProtoBuf.Function>,
    propertyProtos: List<ProtoBuf.Property>,
) {
    val isInsideClassBody = parentStub.elementType == KtNodeTypes.CLASS_BODY
    var currentCompanionBlockBody: StubElement<out PsiElement>? = null
    fun wrapIntoCompanionBlockOnDemand(
        flags: Int,
        flagField: Flags.BooleanFlagField,
        action: (parentStub: StubElement<out PsiElement>) -> Unit,
    ) {
        val parentStub = when {
            !isInsideClassBody -> parentStub
            flagField[flags] -> currentCompanionBlockBody
                ?: buildCompanionBlockWithBody(parentStub).also {
                    currentCompanionBlockBody = it
                }

            else -> {
                currentCompanionBlockBody = null
                parentStub
            }
        }

        action(parentStub)
    }

    for (propertyProto in propertyProtos) {
        ProgressManager.checkCanceled()

        val flags = propertyProto.flags
        if (mustNotBeWrittenToStubs(flags)) {
            continue
        }

        wrapIntoCompanionBlockOnDemand(flags, Flags.IS_STATIC_PROPERTY) {
            PropertyClsStubBuilder(it, outerContext, protoContainer, propertyProto).build()
        }
    }

    for (functionProto in functionProtos) {
        ProgressManager.checkCanceled()

        val flags = functionProto.flags
        if (mustNotBeWrittenToStubs(flags)) {
            continue
        }

        wrapIntoCompanionBlockOnDemand(flags, Flags.IS_STATIC_FUNCTION) {
            FunctionClsStubBuilder(it, outerContext, protoContainer, functionProto).build()
        }
    }
}

private fun buildCompanionBlockWithBody(parentStub: StubElement<out PsiElement>): StubElement<out PsiElement> {
    val companionBlockStub = KotlinPlaceHolderStubImpl<KtCompanionBlock>(
        parent = parentStub,
        elementType = KtNodeTypes.COMPANION_BLOCK,
    )

    // Parser treats companion keyword as a modifier, so we need to create a modifier list stub for it
    createModifierListStub(companionBlockStub, listOf(KtTokens.COMPANION_KEYWORD), ProtoBuf.ReturnValueStatus.UNSPECIFIED)

    return KotlinPlaceHolderStubImpl<KtClassBody>(parent = companionBlockStub, elementType = KtNodeTypes.CLASS_BODY)
}

fun createTypeAliasesStubs(
    parentStub: StubElement<out PsiElement>,
    outerContext: ClsStubBuilderContext,
    protoContainer: ProtoContainer,
    typeAliasesProtos: List<ProtoBuf.TypeAlias>
) {
    for (typeAliasProto in typeAliasesProtos) {
        ProgressManager.checkCanceled()

        createTypeAliasStub(parentStub, typeAliasProto, protoContainer, outerContext)
    }
}

fun createConstructorStub(
    parentStub: StubElement<out PsiElement>,
    constructorProto: ProtoBuf.Constructor,
    outerContext: ClsStubBuilderContext,
    protoContainer: ProtoContainer,
    foldedProperties: Map<Name, ProtoBuf.Property>,
) {
    ConstructorClsStubBuilder(parentStub, outerContext, protoContainer, constructorProto, foldedProperties).build()
}

/**
 * @see org.jetbrains.kotlin.analysis.decompiler.psi.text.mustNotBeWrittenToDecompiledText
 */
private fun mustNotBeWrittenToStubs(flags: Int): Boolean {
    return Flags.MEMBER_KIND.get(flags) == MemberKind.FAKE_OVERRIDE
}

abstract class CallableClsStubBuilder(
    parent: StubElement<out PsiElement>,
    outerContext: ClsStubBuilderContext,
    protected val protoContainer: ProtoContainer,
    private val typeParameters: List<ProtoBuf.TypeParameter>
) {
    protected val c = outerContext.child(typeParameters)
    protected val typeStubBuilder = TypeClsStubBuilder(c)
    protected val isTopLevel: Boolean get() = protoContainer is ProtoContainer.Package
    protected val callableStub: StubElement<out PsiElement> by lazy(LazyThreadSafetyMode.NONE) { doCreateCallableStub(parent) }
    protected abstract val callableProto: MessageLite

    fun build() {
        ProgressManager.checkCanceled()

        createModifierListStub()
        val typeConstraintListData = typeStubBuilder.createTypeParameterListStub(callableStub, typeParameters)
        createReceiverTypeReferenceStub()
        createValueParameterList()
        createReturnTypeStub()
        typeStubBuilder.createTypeConstraintListStub(callableStub, typeConstraintListData)
        createCallableSpecialParts()
    }

    abstract val receiverType: ProtoBuf.Type?
    abstract val receiverAnnotations: List<AnnotationWithTarget>

    abstract val returnType: ProtoBuf.Type?
    abstract val contextReceiverTypes: List<ProtoBuf.Type>
    abstract val contextParameters: List<ProtoBuf.ValueParameter>

    private fun createReceiverTypeReferenceStub() {
        receiverType?.let {
            typeStubBuilder.createTypeReferenceStub(callableStub, it, this::receiverAnnotations)
        }
    }

    private fun createReturnTypeStub() {
        returnType?.let {
            typeStubBuilder.createTypeReferenceStub(callableStub, it)
        }
    }

    /**
     * Creates the modifier list of the declaration with its [annotations] and context parameters.
     *
     * The annotations are created first, as this is the order they are printed in and the decompiled text
     * has to be reparsable into the very same stub tree.
     */
    protected fun createModifierListStubForCallableDeclaration(
        flags: Int,
        flagsToTranslate: List<FlagsToModifiers>,
        additionalModifiers: List<KtModifierKeywordToken>,
        returnValueStatus: Flags.FlagField<ProtoBuf.ReturnValueStatus>,
        annotations: List<AnnotationWithTarget>,
    ) {
        val modifierListStub = createModifierListStubForDeclaration(
            callableStub,
            flags,
            flagsToTranslate,
            additionalModifiers,
            returnValueStatus = returnValueStatus,
        )

        createTargetedAnnotationStubs(annotations, modifierListStub)
        createContextParameterStubs(modifierListStub)
    }

    protected fun createContextParameterStubs(modifierListStub: KotlinModifierListStubImpl) {
        val contextParameters = contextParameters
        if (contextParameters.isEmpty()) {
            // Fallback for old metadata where context parameters don't exist (KT-74546)
            return typeStubBuilder.createContextParameterStubsWithoutNames(modifierListStub, contextReceiverTypes)
        }

        val contextParameterListStub = KotlinPlaceHolderStubImpl<KtContextParameterList>(
            parent = modifierListStub,
            elementType = KtNodeTypes.CONTEXT_PARAMETER_LIST,
        )

        typeStubBuilder.createValueParameterStubs(
            contextParameters,
            contextParameterListStub,
            protoContainer,
            callableProto,
            when (callableProto) {
                is ProtoBuf.Function -> AnnotatedCallableKind.FUNCTION
                // Context parameters are declared on getters/setters
                is ProtoBuf.Property -> AnnotatedCallableKind.PROPERTY_GETTER
                else -> error("Unsupported callable proto: ${callableProto::class.simpleName}")
            },
            isContextParameter = true,
        )
    }

    abstract fun createModifierListStub()

    abstract fun createValueParameterList()

    abstract fun doCreateCallableStub(parent: StubElement<out PsiElement>): StubElement<out PsiElement>

    protected open fun createCallableSpecialParts() {}
}

private class FunctionClsStubBuilder(
    parent: StubElement<out PsiElement>,
    outerContext: ClsStubBuilderContext,
    protoContainer: ProtoContainer,
    private val functionProto: ProtoBuf.Function
) : CallableClsStubBuilder(parent, outerContext, protoContainer, functionProto.typeParameterList) {
    override val receiverType: ProtoBuf.Type?
        get() = functionProto.receiverOrCompanionExtensionReceiverType(c.typeTable)

    override val receiverAnnotations: List<AnnotationWithTarget>
        get() {
            return c.components.annotationLoader
                .loadExtensionReceiverParameterAnnotations(protoContainer, functionProto, AnnotatedCallableKind.FUNCTION)
                .map { AnnotationWithTarget(it, AnnotationUseSiteTarget.RECEIVER) }
        }

    override val returnType: ProtoBuf.Type
        get() = functionProto.returnType(c.typeTable)

    override val callableProto: MessageLite
        get() = functionProto

    override val contextReceiverTypes: List<ProtoBuf.Type>
        get() = functionProto.contextReceiverTypes(c.typeTable)

    override val contextParameters: List<ProtoBuf.ValueParameter>
        get() = functionProto.contextParameterList

    override fun createValueParameterList() {
        typeStubBuilder.createValueParameterListStub(callableStub, functionProto, functionProto.valueParameterList, protoContainer)
    }

    override fun createModifierListStub() {
        val flags = functionProto.flags
        val annotations = c.components.annotationLoader.loadCallableAnnotations(
            protoContainer, functionProto, AnnotatedCallableKind.FUNCTION
        )

        createModifierListStubForCallableDeclaration(
            flags = flags,
            flagsToTranslate = buildList {
                add(VISIBILITY)
                add(OPERATOR)
                add(INFIX)
                add(EXTERNAL_FUN)
                add(INLINE)
                add(TAILREC)
                add(SUSPEND)
                add(EXPECT_FUNCTION)

                if (isTopLevel) {
                    add(STATIC_FUNCTION)
                } else {
                    add(MODALITY)
                }
            },
            additionalModifiers = if (functionProto.hasCompanionExtensionReceiver()) listOf(KtTokens.COMPANION_KEYWORD) else emptyList(),
            returnValueStatus = Flags.RETURN_VALUE_STATUS_FUNCTION,
            annotations = annotations.map { AnnotationWithTarget(it, target = null) },
        )
    }

    override fun doCreateCallableStub(parent: StubElement<out PsiElement>): StubElement<out PsiElement> {
        val callableName = c.nameResolver.getName(functionProto.name)

        // Note that arguments passed to stubs here and elsewhere are based on what stabs would be generated based on decompiled code
        // As functions are never decompiled to fun f() = 1 form, hasBlockBody is always true
        // This info is anyway irrelevant for the purposes these stubs are used
        val hasContract = functionProto.hasContract()
        return KotlinFunctionStubImpl(
            parent,
            callableName.ref(),
            isTopLevel,
            c.containerFqName.child(callableName),
            isExtension = functionProto.hasReceiver() || functionProto.hasCompanionExtensionReceiver(),
            hasNoExpressionBody = true,
            hasBody = Flags.MODALITY.get(functionProto.flags) != Modality.ABSTRACT,
            hasTypeParameterListBeforeFunctionName = functionProto.typeParameterList.isNotEmpty(),
            mayHaveContract = hasContract,
            kdocText = functionProto.getExtensionOrNull(KlibMetadataProtoBuf.functionKdoc),
            versionRequirements = c.loadVersionRequirements(functionProto),
            contract = runIf(hasContract) {
                ClsContractBuilder(c, typeStubBuilder).loadContract(
                    contractOwner = ClsContractOwner.Function(functionProto),
                )
            },
            origin = createStubOrigin(protoContainer, c)
        )
    }
}

private class PropertyClsStubBuilder(
    parent: StubElement<out PsiElement>,
    outerContext: ClsStubBuilderContext,
    protoContainer: ProtoContainer,
    private val propertyProto: ProtoBuf.Property
) : CallableClsStubBuilder(parent, outerContext, protoContainer, propertyProto.typeParameterList) {
    private val isVar = Flags.IS_VAR.get(propertyProto.flags)

    override val receiverType: ProtoBuf.Type?
        get() = propertyProto.receiverOrCompanionExtensionReceiverType(c.typeTable)

    override val receiverAnnotations: List<AnnotationWithTarget>
        get() = c.components.annotationLoader
            .loadExtensionReceiverParameterAnnotations(protoContainer, propertyProto, AnnotatedCallableKind.PROPERTY_GETTER)
            .map { AnnotationWithTarget(it, AnnotationUseSiteTarget.RECEIVER) }

    override val returnType: ProtoBuf.Type
        get() = propertyProto.returnType(c.typeTable)

    override val contextParameters: List<ProtoBuf.ValueParameter>
        get() = propertyProto.contextParameterList

    override val contextReceiverTypes: List<ProtoBuf.Type>
        get() = propertyProto.contextReceiverTypes(c.typeTable)

    override val callableProto: MessageLite
        get() = propertyProto

    override fun createValueParameterList() {
    }

    override fun createModifierListStub() {
        val flags = propertyProto.flags
        val propertyAnnotations =
            c.components.annotationLoader.loadCallableAnnotations(protoContainer, propertyProto, AnnotatedCallableKind.PROPERTY)
        val backingFieldAnnotations =
            c.components.annotationLoader.loadPropertyBackingFieldAnnotations(protoContainer, propertyProto)
        val delegateFieldAnnotations =
            c.components.annotationLoader.loadPropertyDelegateFieldAnnotations(protoContainer, propertyProto)

        val allAnnotations = buildList {
            propertyAnnotations.mapTo(this) { AnnotationWithTarget(it, null) }
            backingFieldAnnotations.mapTo(this) { AnnotationWithTarget(it, AnnotationUseSiteTarget.FIELD) }
            delegateFieldAnnotations.mapTo(this) { AnnotationWithTarget(it, AnnotationUseSiteTarget.PROPERTY_DELEGATE_FIELD) }
        }

        createModifierListStubForCallableDeclaration(
            flags = flags,
            flagsToTranslate = propertyFlagsToTranslate(
                isVar = isVar,
                isTopLevel = isTopLevel,
                isConst = Flags.IS_CONST[flags],
            ),
            additionalModifiers = if (propertyProto.hasCompanionExtensionReceiver()) listOf(KtTokens.COMPANION_KEYWORD) else emptyList(),
            returnValueStatus = Flags.RETURN_VALUE_STATUS_PROPERTY,
            annotations = allAnnotations,
        )
    }

    override fun doCreateCallableStub(parent: StubElement<out PsiElement>): StubElement<out PsiElement> {
        val callableName = c.nameResolver.getName(propertyProto.name)
        val initializer = c.components.annotationLoader.loadPropertyInitializer(protoContainer, propertyProto)

        // Note that arguments passed to stubs here and elsewhere are based on what stabs would be generated based on decompiled code
        // This info is anyway irrelevant for the purposes these stubs are used
        val isDelegatedProperty = Flags.IS_DELEGATED[propertyProto.flags]
        return KotlinPropertyStubImpl(
            parent,
            callableName.ref(),
            isVar,
            isTopLevel,
            hasDelegate = isDelegatedProperty,
            hasDelegateExpression = isDelegatedProperty,
            hasInitializer = initializer != null,
            isExtension = propertyProto.hasReceiver() || propertyProto.hasCompanionExtensionReceiver(),
            hasReturnTypeRef = true,
            fqName = c.containerFqName.child(callableName),
            initializer,
            origin = createStubOrigin(protoContainer, c),
            hasBackingField = propertyProto.getExtensionOrNull(JvmProtoBuf.propertySignature)?.hasField(),
            kdocText = propertyProto.getExtensionOrNull(KlibMetadataProtoBuf.propertyKdoc),
            versionRequirements = c.loadVersionRequirements(propertyProto),
        )
    }

    override fun createCallableSpecialParts() {
        val propertyStub = callableStub as KotlinPropertyStubImpl
        if (propertyStub.hasInitializer && !propertyStub.hasDelegate) {
            createInitializerStub(propertyStub)
        }

        createGetterStubsIfNeeded(callableStub)
        createSetterStubsIfNeeded(callableStub)
    }

    /**
     * The initializer of a compiled property is the value the metadata holds, and an initializer is a stubbed position,
     * so the very same subtree an annotation argument gets is built here and printed from by the decompiler.
     *
     * A value with no source form keeps the [COMPILED_DEFAULT_INITIALIZER] placeholder, a plain reference.
     */
    private fun createInitializerStub(propertyStub: KotlinPropertyStubImpl) {
        val value = propertyStub.constantInitializer
        if (value != null && value.isRepresentableAsStub()) {
            createValueStub(propertyStub, value, containerClassId = (protoContainer as? ProtoContainer.Class)?.classId)
        } else {
            KotlinNameReferenceExpressionStubImpl(
                parent = propertyStub,
                referencedNameRef = StringRef.fromString(COMPILED_DEFAULT_INITIALIZER),
                isClassRef = false,
            )
        }
    }

    private fun createGetterStubsIfNeeded(callableStub: StubElement<*>) {
        val propertyFlags = propertyProto.flags
        if (!Flags.HAS_GETTER[propertyFlags]) return

        val getterFlags = if (propertyProto.hasGetterFlags()) {
            propertyProto.getterFlags
        } else {
            getDefaultPropertyAccessorFlags(propertyFlags)
        }

        val annotations = loadAccessorAnnotations(AnnotatedCallableKind.PROPERTY_GETTER)
        val kdocText = propertyProto.getExtensionOrNull(KlibMetadataProtoBuf.propertyGetterKdoc)
        if (annotations.isEmpty() && kdocText == null && !shouldGenerateAccessor(propertyFlags = propertyFlags, accessorFlags = getterFlags)) {
            return
        }

        val isNotDefault = Flags.IS_NOT_DEFAULT.get(getterFlags)
        val hasContract = propertyProto.hasGetterContract()
        val getterStub = KotlinPropertyAccessorStubImpl(
            parent = callableStub,
            isGetter = true,
            hasBody = isNotDefault,
            hasNoExpressionBody = true,
            mayHaveContract = hasContract,
            contract = runIf(hasContract) {
                ClsContractBuilder(c, typeStubBuilder).loadContract(
                    contractOwner = ClsContractOwner.PropertyAccessor(propertyProto, isGetter = true),
                )
            },
            kdocText = kdocText,
        )

        createModifierListAndAnnotationStubsForAccessor(
            accessorStub = getterStub,
            accessorFlags = getterFlags,
            annotations = annotations,
        )

        // Getter with a body expect to have a value parameter list
        if (isNotDefault) {
            KotlinPlaceHolderStubImpl<KtParameterList>(parent = getterStub, elementType = KtNodeTypes.VALUE_PARAMETER_LIST)
        }
    }

    private fun createSetterStubsIfNeeded(callableStub: StubElement<*>) {
        val propertyFlags = propertyProto.flags
        if (!Flags.HAS_SETTER[propertyFlags]) return

        val setterFlags = if (propertyProto.hasSetterFlags()) {
            propertyProto.setterFlags
        } else {
            getDefaultPropertyAccessorFlags(propertyFlags)
        }

        val annotations = loadAccessorAnnotations(AnnotatedCallableKind.PROPERTY_SETTER)
        val kdocText = propertyProto.getExtensionOrNull(KlibMetadataProtoBuf.propertySetterKdoc)
        if (annotations.isEmpty() && kdocText == null && !shouldGenerateAccessor(propertyFlags = propertyFlags, accessorFlags = setterFlags)) {
            return
        }

        val isNotDefault = Flags.IS_NOT_DEFAULT.get(setterFlags)
        val hasContract = propertyProto.hasSetterContract()
        val setterStub = KotlinPropertyAccessorStubImpl(
            parent = callableStub,
            isGetter = false,
            hasBody = isNotDefault,
            hasNoExpressionBody = true,
            mayHaveContract = hasContract,
            contract = runIf(hasContract) {
                ClsContractBuilder(c, typeStubBuilder).loadContract(
                    contractOwner = ClsContractOwner.PropertyAccessor(propertyProto, isGetter = false),
                )
            },
            kdocText = kdocText,
        )

        createModifierListAndAnnotationStubsForAccessor(
            accessorStub = setterStub,
            accessorFlags = setterFlags,
            annotations = annotations,
        )

        if (propertyProto.hasSetterValueParameter()) {
            typeStubBuilder.createValueParameterListStub(
                setterStub,
                propertyProto,
                listOf(propertyProto.setterValueParameter),
                protoContainer,
                AnnotatedCallableKind.PROPERTY_SETTER,
            )
        }
    }

    private fun shouldGenerateAccessor(propertyFlags: Int, accessorFlags: Int): Boolean = when {
        Flags.IS_NOT_DEFAULT.get(accessorFlags) -> true
        Flags.IS_INLINE_ACCESSOR.get(accessorFlags) -> true
        Flags.IS_EXTERNAL_ACCESSOR.get(accessorFlags) -> true
        Flags.VISIBILITY.get(accessorFlags) != Flags.VISIBILITY.get(propertyFlags) -> true
        Flags.MODALITY.get(accessorFlags) != Flags.MODALITY.get(propertyFlags) -> true
        else -> false
    }

    /**
     * Per documentation on [ProtoBuf.Property.getGetterFlags], if an accessor flags field is absent, its value should be computed
     * by taking hasAnnotations/visibility/modality from property flags, and using false for the rest
     */
    private fun getDefaultPropertyAccessorFlags(flags: Int): Int = Flags.getAccessorFlags(
        Flags.HAS_ANNOTATIONS[flags],
        Flags.VISIBILITY[flags],
        Flags.MODALITY[flags],
        false,
        false,
        false,
    )

    private fun loadAccessorAnnotations(
        callableKind: AnnotatedCallableKind,
    ): List<AnnotationWithArgs> =
        c.components.annotationLoader.loadCallableAnnotations(
            protoContainer,
            propertyProto,
            callableKind,
        )

    private fun createModifierListAndAnnotationStubsForAccessor(
        accessorStub: KotlinPropertyAccessorStubImpl,
        accessorFlags: Int,
        annotations: List<AnnotationWithArgs>,
    ) {
        val modifierList = createModifierListStubForDeclaration(
            accessorStub,
            accessorFlags,
            ACCESSOR_FLAGS,
            additionalModifiers = emptyList(),
            returnValueStatus = null,
        )

        if (annotations.isNotEmpty()) {
            createAnnotationStubs(annotations, modifierList)
        }
    }
}

private class ConstructorClsStubBuilder(
    parent: StubElement<out PsiElement>,
    outerContext: ClsStubBuilderContext,
    protoContainer: ProtoContainer,
    private val constructorProto: ProtoBuf.Constructor,
    private val foldedProperties: Map<Name, ProtoBuf.Property>,
) : CallableClsStubBuilder(parent, outerContext, protoContainer, emptyList()) {
    override val receiverType: ProtoBuf.Type?
        get() = null

    override val receiverAnnotations: List<AnnotationWithTarget>
        get() = emptyList()

    override val returnType: ProtoBuf.Type?
        get() = null

    override val contextParameters: List<ProtoBuf.ValueParameter>
        get() = emptyList()

    /**
     * The context receivers of a class compiled with them, which are parameters of every constructor of the class.
     */
    override val contextReceiverTypes: List<ProtoBuf.Type>
        get() = (protoContainer as ProtoContainer.Class).classProto.contextReceiverTypes(c.typeTable)

    override val callableProto: MessageLite
        get() = constructorProto

    override fun createValueParameterList() {
        typeStubBuilder.createValueParameterListStub(
            callableStub,
            constructorProto,
            constructorProto.valueParameterList,
            protoContainer,
            foldedProperties = foldedProperties,
        )
    }

    override fun createModifierListStub() {
        val flags = constructorProto.flags
        val annotations = c.components.annotationLoader.loadCallableAnnotations(
            protoContainer, constructorProto, AnnotatedCallableKind.FUNCTION
        )

        createModifierListStubForCallableDeclaration(
            flags = flags,
            flagsToTranslate = listOf(VISIBILITY),
            additionalModifiers = emptyList(),
            returnValueStatus = Flags.RETURN_VALUE_STATUS_CTOR,
            annotations = annotations.map { AnnotationWithTarget(it, target = null) },
        )
    }

    override fun doCreateCallableStub(parent: StubElement<out PsiElement>): StubElement<out PsiElement> {
        val name = (protoContainer as ProtoContainer.Class).classId.shortClassName.ref()
        // Note that arguments passed to stubs here and elsewhere are based on what stabs would be generated based on decompiled code
        // As decompiled code for secondary constructor would be just constructor(args) { /* compiled code */ } every secondary constructor
        // delegated call is not to this (as there is no this keyword) and it has body (while primary does not have one)
        // This info is anyway irrelevant for the purposes these stubs are used
        return if (Flags.IS_SECONDARY.get(constructorProto.flags))
            KotlinSecondaryConstructorStubImpl(
                parent = parent,
                containingClassName = name,
                hasBody = true,
                isDelegatedCallToThis = false,
                isExplicitDelegationCall = false,
                mayHaveContract = false, // constructors don't have contracts in the metadata yet
                kdocText = constructorProto.getExtensionOrNull(KlibMetadataProtoBuf.constructorKdoc),
                versionRequirements = c.loadVersionRequirements(constructorProto),
            )
        else
            KotlinPrimaryConstructorStubImpl(
                parent = parent,
                containingClassName = name,
                kdocText = constructorProto.getExtensionOrNull(KlibMetadataProtoBuf.constructorKdoc),
                versionRequirements = c.loadVersionRequirements(constructorProto),
            )
    }
}
