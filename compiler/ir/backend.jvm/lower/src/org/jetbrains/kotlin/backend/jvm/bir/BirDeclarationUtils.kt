/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.bir

import org.jetbrains.kotlin.bir.*
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.DescriptorVisibility
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.UNDEFINED_OFFSET
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrStarProjection
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.impl.IrSimpleTypeImpl
import org.jetbrains.kotlin.ir.types.impl.irRichErrorType
import org.jetbrains.kotlin.ir.types.impl.makeTypeProjection
import org.jetbrains.kotlin.ir.util.copyAnnotations
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames

// Declaration builders and copying on BIR. They follow the IR functions of the same names; the differences are noted.

private val session: BirSession get() = BirSession.current!!

/**
 * A new function with the properties `IrFunctionBuilder` has by default. The IR builders leave the return type unset until
 * the caller assigns it; here the caller passes a placeholder in that case.
 */
internal fun newBirFunction(
    startOffset: Int,
    endOffset: Int,
    origin: IrDeclarationOrigin,
    name: Name,
    returnType: IrType,
    visibility: DescriptorVisibility = DescriptorVisibilities.PUBLIC,
    modality: Modality = Modality.FINAL,
    isSuspend: Boolean = false,
): BirFunctionImpl = BirFunctionImpl().apply {
    initOffsets(startOffset, endOffset)
    markFilled()
    this.origin = origin
    this.name = name
    this.visibility = visibility
    this.modality = modality
    this.returnType = returnType
    this.isSuspend = isSuspend
}

/**
 * Sets what `IrFunctionBuilder.updateFrom` copies.
 */
internal fun BirFunction.updateFrom(from: BirFunction) {
    initOffsets(from.startOffset, from.endOffset)
    origin = from.origin
    visibility = from.visibility
    when (this) {
        is BirFunctionImpl -> containerSource = from.containerSource
        is BirConstructorImpl -> containerSource = from.containerSource
    }
    isInline = from.isInline
    isExternal = from.isExternal
    isExpect = from.isExpect
    if (this is BirSimpleFunction) {
        if (from is BirSimpleFunction) {
            modality = from.modality
            isTailrec = from.isTailrec
            isSuspend = from.isSuspend
            isOperator = from.isOperator
            isInfix = from.isInfix
            isFakeOverride = from.isFakeOverride
        } else {
            modality = Modality.FINAL
            isTailrec = false
            isSuspend = false
            isOperator = false
            isInfix = false
        }
    }
    if (this is BirConstructor && from is BirConstructor) {
        isPrimary = from.isPrimary
    }
}

internal fun newBirConstructor(
    origin: IrDeclarationOrigin,
    returnType: IrType,
    visibility: DescriptorVisibility = DescriptorVisibilities.PUBLIC,
): BirConstructorImpl = BirConstructorImpl().apply {
    initOffsets(UNDEFINED_OFFSET, UNDEFINED_OFFSET)
    markFilled()
    this.origin = origin
    this.name = SpecialNames.INIT
    this.visibility = visibility
    this.returnType = returnType
}

internal fun BirFunction.addValueParameter(
    name: Name,
    type: IrType,
    origin: IrDeclarationOrigin = IrDeclarationOrigin.DEFINED,
): BirValueParameter {
    val parameter = BirValueParameterImpl().apply {
        initOffsets(UNDEFINED_OFFSET, UNDEFINED_OFFSET)
        markFilled()
        this.origin = origin
        this.name = name
        this.type = type
        this.kind = IrParameterKind.Regular
    }
    parameters = parameters + parameter
    return parameter
}

internal fun BirFunction.addValueParameter(name: String, type: IrType, origin: IrDeclarationOrigin = IrDeclarationOrigin.DEFINED) =
    addValueParameter(Name.identifier(name), type, origin)

internal val BirTypeParametersContainer.classIfConstructor: BirTypeParametersContainer
    get() = if (this is BirConstructor) parentAsClass else this

internal fun BirTypeParameter.irSymbolOwner(): IrTypeParameter = session.irIdentityOf(this) as IrTypeParameter

/**
 * `IrType.remapTypeParameters` with the mapping given for the IR type parameters.
 */
internal fun IrType.remapIrTypeParameters(remap: (IrTypeParameter) -> IrTypeParameter): IrType {
    if (this !is IrSimpleType) return this
    if (errorUnionElements.isNotEmpty()) {
        return irRichErrorType(
            anyClassifier = classifier,
            errorUnionElements = errorUnionElements.map { it.remapIrTypeParameters(remap) as IrSimpleType },
            annotations = annotations,
        )
    }
    return when (val classifier = classifier.owner) {
        is IrTypeParameter -> IrSimpleTypeImpl(remap(classifier).symbol, nullability, arguments, annotations)
        is org.jetbrains.kotlin.ir.declarations.IrClass -> IrSimpleTypeImpl(
            classifier.symbol,
            nullability,
            arguments.map {
                when (it) {
                    is IrTypeProjection -> makeTypeProjection(it.type.remapIrTypeParameters(remap), it.variance)
                    is IrStarProjection -> it
                }
            },
            annotations
        )
        else -> this
    }
}

/**
 * Replaces the type parameters in this type: a parameter is asked of [remap], which gets and returns BIR type parameters.
 */
internal fun IrType.remapBirTypeParameters(remap: (BirTypeParameter) -> BirTypeParameter): IrType =
    remapIrTypeParameters { classifier ->
        val original = session.birOf(classifier) as BirTypeParameter
        val replacement = remap(original)
        if (replacement === original) classifier else replacement.irSymbolOwner()
    }

/**
 * Substitutes the type parameters occurring in this type: `P` is replaced by `srcToDstParameterMap[P]` if there is one,
 * else by the parameter of [target] with the same index if `P` is a parameter of [source].
 */
internal fun IrType.remapTypeParameters(
    source: BirTypeParametersContainer,
    target: BirTypeParametersContainer,
    srcToDstParameterMap: Map<BirTypeParameter, BirTypeParameter>? = null,
): IrType =
    remapBirTypeParameters { classifier ->
        srcToDstParameterMap?.get(classifier) ?: if (classifier.parent === source) target.typeParameters[classifier.index] else classifier
    }

internal fun BirTypeParameter.copyToWithoutSuperTypes(
    index: Int = this.index,
    origin: IrDeclarationOrigin = this.origin,
): BirTypeParameter {
    val source = this
    return BirTypeParameterImpl().apply {
        initOffsets(source.startOffset, source.endOffset)
        markFilled()
        this.name = source.name
        this.origin = origin
        this.index = index
        this.variance = source.variance
        this.isReified = source.isReified
    }
}

internal fun BirTypeParametersContainer.copyTypeParameters(
    srcTypeParameters: List<BirTypeParameter>,
    origin: IrDeclarationOrigin? = null,
    parameterMap: Map<BirTypeParameter, BirTypeParameter>? = null,
): List<BirTypeParameter> {
    val shift = typeParameters.size
    val oldToNewParameterMap = parameterMap.orEmpty().toMutableMap()
    // Any type parameter can figure in a boundary type for any other parameter.
    // Therefore, we first copy the parameters themselves, then set up their supertypes.
    val newTypeParameters = srcTypeParameters.mapIndexed { i, sourceParameter ->
        sourceParameter.copyToWithoutSuperTypes(index = i + shift, origin = origin ?: sourceParameter.origin).also {
            it.annotations = it.annotations + sourceParameter.copyAnnotations()
            oldToNewParameterMap[sourceParameter] = it
        }
    }
    typeParameters = typeParameters + newTypeParameters
    val target = this
    for ([srcParameter, dstParameter] in srcTypeParameters.zip(newTypeParameters)) {
        val sourceParent = srcParameter.parent as BirTypeParametersContainer
        dstParameter.superTypes = srcParameter.superTypes.map { it.remapTypeParameters(sourceParent, target, oldToNewParameterMap) }
    }
    return newTypeParameters
}

internal fun BirTypeParametersContainer.copyTypeParametersFrom(
    source: BirTypeParametersContainer,
    origin: IrDeclarationOrigin? = null,
    parameterMap: Map<BirTypeParameter, BirTypeParameter>? = null,
) = copyTypeParameters(source.typeParameters, origin, parameterMap)

/**
 * Copies a value parameter into [target], which does not get it added to its parameters.
 *
 * [valueParametersMapping] plays the role of the map of symbols in the IR function: the value for this parameter, if there is one,
 * is an empty parameter that becomes the copy, so that the default values copied before can refer to it.
 */
internal fun BirValueParameter.copyTo(
    target: BirFunction,
    origin: IrDeclarationOrigin = this.origin,
    startOffset: Int = this.startOffset,
    endOffset: Int = this.endOffset,
    name: Name = this.name,
    type: IrType = this.type,
    varargElementType: IrType? = this.varargElementType,
    defaultValue: BirExpressionBody? = this.defaultValue,
    isCrossinline: Boolean = this.isCrossinline,
    isNoinline: Boolean = this.isNoinline,
    isAssignable: Boolean = this.isAssignable,
    kind: IrParameterKind = this.kind,
    typeParametersMapping: Map<BirTypeParameter, BirTypeParameter> = emptyMap(),
    valueParametersMapping: Map<BirValueParameter, BirValueParameter> = emptyMap(),
): BirValueParameter {
    val source = this
    val sourceContainer = (parent as BirTypeParametersContainer).classIfConstructor
    fun remapTypeParameter(typeParameter: BirTypeParameter): BirTypeParameter {
        typeParametersMapping[typeParameter]?.let { return it }
        if (typeParameter.parent !== sourceContainer) return typeParameter
        return target.classIfConstructor.typeParameters.getOrNull(typeParameter.index) ?: typeParameter
    }

    val copy = (valueParametersMapping[source] ?: BirValueParameterImpl()) as BirValueParameterImpl
    val defaultValueCopy = defaultValue?.let { copyDefaultValue(it, target, typeParametersMapping, valueParametersMapping) }
    copy.initOffsets(startOffset, endOffset)
    copy.markFilled()
    copy.origin = origin
    copy.kind = kind
    copy.name = name
    copy.type = type.remapBirTypeParameters(::remapTypeParameter)
    copy.isAssignable = isAssignable
    copy.varargElementType = varargElementType?.remapBirTypeParameters(::remapTypeParameter)
    copy.isCrossinline = isCrossinline
    copy.isNoinline = isNoinline
    copy.isHidden = false
    copy.defaultValue = defaultValueCopy
    copy.annotations = copy.annotations + source.copyAnnotations()
    return copy
}

/**
 * The copy of [defaultValue], a default value of this parameter, that `copyTo` gives to the copy of this parameter in [target].
 */
internal fun BirValueParameter.copyDefaultValue(
    defaultValue: BirExpressionBody,
    target: BirFunction,
    typeParametersMapping: Map<BirTypeParameter, BirTypeParameter> = emptyMap(),
    valueParametersMapping: Map<BirValueParameter, BirValueParameter> = emptyMap(),
): BirExpressionBody {
    val sourceContainer = (parent as BirTypeParametersContainer).classIfConstructor
    fun remapTypeParameter(typeParameter: BirTypeParameter): BirTypeParameter {
        typeParametersMapping[typeParameter]?.let { return it }
        if (typeParameter.parent !== sourceContainer) return typeParameter
        return target.classIfConstructor.typeParameters.getOrNull(typeParameter.index) ?: typeParameter
    }

    val copier = BirDeepCopier(session)
    for ([original, replacement] in valueParametersMapping) {
        copier.remap(original, replacement)
    }
    copier.typeRemapper = { it.remapBirTypeParameters(::remapTypeParameter) }
    return copier.copy(defaultValue)
}

internal fun BirFunction.copyParametersFrom(
    from: BirFunction,
    typeParameterMap: Map<BirTypeParameter, BirTypeParameter> = emptyMap(),
) {
    val valueParametersMap = from.parameters.associateWith { BirValueParameterImpl() as BirValueParameter }
    parameters = parameters + from.parameters.map {
        it.copyTo(this, typeParametersMapping = typeParameterMap, valueParametersMapping = valueParametersMap)
    }
}

/**
 * Copies the value parameters, the dispatch receiver and the extension receiver of [source] to regular parameters of this function.
 */
internal fun BirFunction.copyValueParametersToStatic(
    source: BirFunction,
    origin: IrDeclarationOrigin,
    dispatchReceiverType: IrType? = source.dispatchReceiverParameter?.type,
    typeParameterMapping: Map<BirTypeParameter, BirTypeParameter> = emptyMap(),
) {
    val target = this
    val parameterMapping = LinkedHashMap<BirValueParameter, BirValueParameter>()
    val copies = source.parameters.map { param ->
        val name = when (param.kind) {
            IrParameterKind.DispatchReceiver -> Name.identifier("\$this")
            IrParameterKind.ExtensionReceiver -> Name.identifier("\$receiver")
            IrParameterKind.Context, IrParameterKind.Regular -> param.name
        }
        val parameterOrigin = when (param.kind) {
            IrParameterKind.DispatchReceiver, IrParameterKind.ExtensionReceiver -> param.origin
            IrParameterKind.Context, IrParameterKind.Regular -> origin
        }
        val type = if (param.kind == IrParameterKind.DispatchReceiver) dispatchReceiverType!! else param.type

        param.copyTo(
            target,
            origin = parameterOrigin,
            type = type,
            name = name,
            kind = IrParameterKind.Regular,
            typeParametersMapping = typeParameterMapping,
            valueParametersMapping = parameterMapping,
        ).also {
            parameterMapping[param] = it
        }
    }
    target.parameters = target.parameters + copies
}

/**
 * Moves the body of this function to [target]: the references to the parameters and the returns from this function
 * are redirected.
 */
internal fun BirFunction.moveBodyTo(target: BirFunction, arguments: Map<BirValueParameter, BirValueDeclaration>): BirBody? {
    val source = this
    val body = body ?: return null
    val visitor = object : BirVisitor() {
        override fun visitElement(element: BirElementBase) {
            when (element) {
                is BirGetValue -> arguments[element.symbol.owner]?.let {
                    element.type = it.type
                    element.symbol = it.symbol
                }
                is BirSetValue -> arguments[element.symbol.owner]?.let { element.symbol = it.symbol }
                is BirReturn -> if (element.returnTargetSymbol === source.symbol) element.returnTargetSymbol = target.symbol
                is BirBlock -> {
                    // Might be an inline lambda argument; if the function has already been moved out, visit it explicitly.
                    if (element.origin == IrStatementOrigin.LAMBDA || element.origin == IrStatementOrigin.ANONYMOUS_FUNCTION) {
                        val last = element.statements.lastOrNull()
                        if (last is BirFunctionReference && element.statements.none { it is BirFunction }) {
                            (last.symbol.owner as BirElementBase).acceptChildren(this)
                        }
                    }
                }
                else -> {}
            }
            element.acceptChildren(this)
        }
    }
    visitor.visitElement(body as BirElementBase)
    return body
}

internal fun BirFunction.moveBodyTo(target: BirFunction): BirBody? =
    moveBodyTo(target, parameters.zip(target.parameters).toMap())

internal val BirFunction.nonDispatchParameters: List<BirValueParameter>
    get() = parameters.filter { it.kind != IrParameterKind.DispatchReceiver }

internal val BirClass.functions: List<BirSimpleFunction>
    get() = declarations.filterIsInstance<BirSimpleFunction>()

/**
 * The BIR element of an IR declaration found by the code that reads IR declarations.
 */
@Suppress("UNCHECKED_CAST")
internal fun <T : BirElement> IrElement.bir(): T = session.birOf(this) as T
