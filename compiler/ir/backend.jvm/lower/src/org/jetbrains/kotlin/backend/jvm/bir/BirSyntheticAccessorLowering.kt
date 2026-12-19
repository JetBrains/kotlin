/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.bir

import org.jetbrains.kotlin.backend.common.ScopeWithIr
import org.jetbrains.kotlin.backend.common.descriptors.synthesizedString
import org.jetbrains.kotlin.backend.common.lower.inline.SyntheticAccessorGenerator
import org.jetbrains.kotlin.backend.common.lower.inline.SyntheticAccessorGenerator.Companion.CONSTRUCTOR_MARKER_PARAMETER_NAME
import org.jetbrains.kotlin.backend.jvm.JvmBackendContext
import org.jetbrains.kotlin.backend.jvm.JvmLoweredDeclarationOrigin
import org.jetbrains.kotlin.backend.jvm.JvmSyntheticAccessorGenerator
import org.jetbrains.kotlin.backend.jvm.hiddenConstructorMangledParams
import org.jetbrains.kotlin.backend.jvm.hiddenConstructorOfSealedClass
import org.jetbrains.kotlin.ir.util.erasedUpperBound
import org.jetbrains.kotlin.backend.jvm.ir.holdsUnderlyingInlineClassValue
import org.jetbrains.kotlin.backend.jvm.ir.isInlineFunctionCall
import org.jetbrains.kotlin.backend.jvm.isExposedByMakingPublic
import org.jetbrains.kotlin.backend.jvm.lower.IndyLambdaMetafactoryLowering
import org.jetbrains.kotlin.backend.jvm.lower.SyntheticAccessorLowering
import org.jetbrains.kotlin.backend.jvm.withValueClassParameterName
import org.jetbrains.kotlin.backend.jvm.withoutJvmExposeBoxedAnnotation
import org.jetbrains.kotlin.bir.*
import org.jetbrains.kotlin.codegen.AsmUtil
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.UNDEFINED_OFFSET
import org.jetbrains.kotlin.ir.builders.Scope
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.IrConstKind
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.defaultType
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.isBuiltInSuspendCoroutine
import org.jetbrains.kotlin.ir.util.isBuiltInSuspendCoroutineUninterceptedOrReturn
import org.jetbrains.kotlin.load.java.JavaDescriptorVisibilities
import org.jetbrains.kotlin.load.java.ValueClassParameterNames
import org.jetbrains.kotlin.name.Name
import org.jetbrains.org.objectweb.asm.Opcodes

/**
 * The scopes in which inline functions and lambdas are called, as `IrInlineScopeResolver` collects them, taken from the index.
 */
internal class BirInlineScopeResolver(
    private val context: BirJvmContext,
    inlineCallsAndFunctions: BirIndexKey<BirElement>,
) {
    private class CallSite(val scope: BirElement?, val approximateToPackage: Boolean)

    private val inlineCallSites = HashMap<BirElement, CallSite>()
    private val privateInlineFunctionCallSites = HashMap<BirFunction, MutableSet<BirDeclaration>>()

    init {
        context.session.forEach(inlineCallsAndFunctions) { element ->
            when (element) {
                is BirSimpleFunction -> if (element.isPrivateInline) privateInlineFunctionCallSites.putIfAbsent(element, LinkedHashSet())
                is BirFunctionAccessExpression -> visitFunctionAccess(element)
                else -> {}
            }
        }
    }

    private fun visitFunctionAccess(expression: BirFunctionAccessExpression) {
        val function = expression.symbol.owner
        val scope = enclosingDeclaration(expression)
        if (expression is BirCall && function is BirSimpleFunction && function.isPrivateInline && scope != null) {
            privateInlineFunctionCallSites.getOrPut(function) { LinkedHashSet() }.add(scope)
        }
        if (context.ir(function).isInlineFunctionCall(context.irContext)) {
            for ([index, parameter] in function.parameters.withIndex()) {
                val lambda = expression.arguments[index]?.unwrapRichInlineLambda() ?: continue
                // suspendCoroutine and suspendCoroutineUninterceptedOrReturn accept crossinline lambdas to disallow non-local returns,
                // but these lambdas are effectively inline
                inlineCallSites[lambda.invokeFunction] =
                    CallSite(scope!!, approximateToPackage = parameter.isCrossinline && !function.isCoroutineIntrinsic())
            }
        }
    }

    private fun BirStatement.unwrapRichInlineLambda(): BirRichFunctionReference? = when (this) {
        is BirBlock -> statements.lastOrNull()?.unwrapRichInlineLambda()
        is BirRichFunctionReference -> takeIf { it.origin == org.jetbrains.kotlin.ir.expressions.IrStatementOrigin.INLINE_LAMBDA }
        else -> null
    }

    private fun enclosingDeclaration(element: BirElement): BirDeclaration? {
        var current = element.treeParent
        while (current != null) {
            if (current is BirDeclaration && current !is BirVariable) return current
            current = current.treeParent
        }
        return null
    }

    private val BirSimpleFunction.isPrivateInline
        get() = isInline && DescriptorVisibilities.isPrivate(visibility)

    private fun BirFunction.isCoroutineIntrinsic(): Boolean {
        val ir = context.ir(this)
        return ir.isBuiltInSuspendCoroutine() || ir.isBuiltInSuspendCoroutineUninterceptedOrReturn()
    }

    /**
     * The class from which all accesses in [scope] will be done after bytecode generation, or at least the package fragment,
     * or `null` if the space of potential call sites is unconstrained.
     */
    fun findContainer(scope: BirElement): BirDeclarationContainer? =
        findContainer(scope, approximateToPackage = false)

    private tailrec fun findContainer(scope: BirElement?, approximateToPackage: Boolean): BirDeclarationContainer? {
        val callSite = inlineCallSites[scope]
        return when {
            callSite != null -> findContainer(callSite.scope, approximateToPackage || callSite.approximateToPackage)
            scope is BirFunction && scope.isInline -> {
                val callSites = privateInlineFunctionCallSites[scope] ?: return null
                // Mark to avoid infinite recursion on self-recursive inline functions.
                inlineCallSites[scope] = CallSite(scope = null, approximateToPackage = false)
                val commonCallSite = when {
                    callSites.isEmpty() -> CallSite(scope.parent, approximateToPackage = false)
                    callSites.size == 1 -> CallSite(callSites.single(), approximateToPackage = false)
                    else -> {
                        @Suppress("NON_TAIL_RECURSIVE_CALL")
                        val results = callSites.map { findContainer(it, approximateToPackage = false) ?: return null }
                        // If all call sites are within a single class, use it. Otherwise, all scopes must be within
                        // the current file's package.
                        val single = results.first().takeIf { results.all { other -> it === other } }
                        CallSite(single ?: scope.parent, approximateToPackage = single == null)
                    }
                }
                inlineCallSites[scope] = commonCallSite
                findContainer(commonCallSite.scope, approximateToPackage || commonCallSite.approximateToPackage)
            }
            scope is BirClass && !approximateToPackage -> scope
            scope is BirDeclaration -> findContainer(scope.parent, approximateToPackage)
            else -> scope as? BirPackageFragment
        }
    }
}

/**
 * The key of [BirInlineScopeResolver]: the calls of functions that may be inlined, and the functions that may be private inline ones.
 */
internal fun BirLoweringPhase.inlineScopeKey(): BirIndexKey<BirElement> =
    BirIndexKey<BirElement>(
        replaces,
        listOf(BirFunctionAccessExpression::class.java, BirSimpleFunction::class.java),
    ) { element ->
        when (element) {
            is BirSimpleFunction -> element.isInline
            is BirFunctionAccessExpression -> element.symbol.owner.let { it.isInline || it is BirConstructor }
            else -> false
        }
    }.also { context.keys += it }

/**
 * The declarations that enclose [element] and open a scope in `IrElementTransformerVoidWithContext`, the outermost first.
 */
private fun scopesOf(element: BirElement): List<BirElement> {
    val result = ArrayList<BirElement>()
    var current: BirElement? = element.treeParent
    while (current != null) {
        if (current.opensScope()) result.add(current)
        current = current.treeParent
    }
    result.reverse()
    return result
}

private fun BirElement.opensScope(): Boolean =
    this is BirFunction || this is BirClass || this is BirValueParameter || this is BirField || this is BirProperty ||
            this is BirAnonymousInitializer || this is BirFile

private fun currentScopeOf(element: BirElement): BirElement {
    var current: BirElement? = element.treeParent
    while (current != null) {
        if (current.opensScope()) return current
        current = current.treeParent
    }
    error("The element is not in a file")
}

internal var BirConstructor.hiddenConstructorMangledParams: BirConstructor?
    get() = (BirSession.current!!.irIdentityOf(this) as IrConstructor).hiddenConstructorMangledParams?.bir()
    set(value) {
        val session = BirSession.current!!
        (session.irIdentityOf(this) as IrConstructor).hiddenConstructorMangledParams = value?.let { session.irIdentityOf(it) as IrConstructor }
    }

internal var BirConstructor.hiddenConstructorOfSealedClass: BirConstructor?
    get() = (BirSession.current!!.irIdentityOf(this) as IrConstructor).hiddenConstructorOfSealedClass?.bir()
    set(value) {
        val session = BirSession.current!!
        (session.irIdentityOf(this) as IrConstructor).hiddenConstructorOfSealedClass = value?.let { session.irIdentityOf(it) as IrConstructor }
    }

/**
 * The parts of `JvmSyntheticAccessorGenerator` that only read declarations: they are asked about the IR declarations,
 * which show the current signatures.
 */
private class AccessorQueries(context: JvmBackendContext) : JvmSyntheticAccessorGenerator(context) {
    fun parentOf(declaration: IrDeclarationWithVisibility, parent: IrDeclarationParent, scopes: List<ScopeWithIr>): IrDeclarationParent =
        declaration.accessorParent(parent, scopes)

    fun modalityIn(parent: IrDeclarationParent): Modality = accessorModality(parent)

    fun functionName(function: IrSimpleFunction, superQualifier: IrClassSymbol?, scopes: List<ScopeWithIr>): Name =
        AccessorNameBuilder().apply {
            buildFunctionName(function, superQualifier, scopes)
            accessorNameSuffix?.let(::contribute)
        }.build()

    fun getterName(field: IrField, superQualifier: IrClassSymbol?): Name =
        AccessorNameBuilder().apply {
            buildFieldGetterName(field, superQualifier)
            accessorNameSuffix?.let(::contribute)
        }.build()

    fun setterName(field: IrField, superQualifier: IrClassSymbol?): Name =
        AccessorNameBuilder().apply {
            buildFieldSetterName(field, superQualifier)
            accessorNameSuffix?.let(::contribute)
        }.build()
}

/**
 * `JvmSyntheticAccessorGenerator` on BIR. The accessors are shared with the generators of all files, on IR and on BIR,
 * through the attributes of the IR declarations they give access to.
 */
private class BirSyntheticAccessorGenerator(private val context: BirJvmContext) {
    private val irContext = context.irContext
    private val session get() = context.session
    private val irBuiltIns = context.irBuiltIns
    private val queries = AccessorQueries(irContext)

    private fun irScopes(at: BirElement): List<ScopeWithIr> =
        scopesOf(at).map { scope ->
            val ir = session.irOf(scope)
            ScopeWithIr(Scope((ir as IrSymbolOwner).symbol), ir)
        }

    private fun BirClassSymbol.irSymbol(): IrClassSymbol = (session.irIdentityOf(owner) as IrClass).symbol

    fun getSyntheticFunctionAccessor(expression: BirFunctionAccessExpression): BirFunction =
        if (expression is BirCall) {
            createAccessor(expression.symbol.owner, expression, expression.dispatchReceiver?.type, expression.superQualifierSymbol)
        } else {
            createAccessor(expression.symbol.owner, expression, null, null)
        }

    fun getSyntheticFunctionAccessor(implFunction: BirFunction, at: BirElement): BirFunction =
        createAccessor(implFunction, at, implFunction.dispatchReceiverParameter?.type, null)

    private fun createAccessor(
        function: BirFunction,
        at: BirElement,
        dispatchReceiverType: IrType?,
        superQualifierSymbol: BirClassSymbol?,
    ): BirFunction {
        val irFunction = context.ir(function)
        val scopes = irScopes(at)
        val irParent = queries.parentOf(irFunction, dispatchReceiverType?.classOrNull?.owner ?: irFunction.parent, scopes)
        check(irParent is IrDeclarationContainer) { "The accessor parent must be IrDeclarationContainer" }
        val parent = irParent.bir<BirDeclarationParent>()
        return SyntheticAccessorGenerator.getOrPutFunctionAccessor(irFunction, irParent, superQualifierSymbol?.irSymbol()) {
            val accessor = when (function) {
                is BirConstructor -> function.makeConstructorAccessor()
                is BirSimpleFunction -> function.makeSimpleFunctionAccessor(superQualifierSymbol, parent, scopes)
                else -> error("Unexpected function")
            }
            session.irIdentityOf(accessor) as IrFunction
        }.bir()
    }

    private fun BirConstructor.makeConstructorAccessor(
        originForConstructorAccessor: IrDeclarationOrigin = IrDeclarationOrigin.SYNTHETIC_ACCESSOR,
    ): BirConstructor {
        val source = this
        val accessor = newBirConstructor(originForConstructorAccessor, returnType = source.returnType)
        accessor.parent = source.parent

        accessor.copyTypeParametersFrom(source, IrDeclarationOrigin.SYNTHETIC_ACCESSOR)
        accessor.copyValueParametersToStatic(source, IrDeclarationOrigin.SYNTHETIC_ACCESSOR)
        if (source.parentAsClass.modality == Modality.SEALED) {
            for (accessorValueParameter in accessor.parameters) {
                accessorValueParameter.annotations = emptyList()
            }
        }

        accessor.returnType = source.returnType.remapTypeParameters(source, accessor)

        accessor.addValueParameter(
            CONSTRUCTOR_MARKER_PARAMETER_NAME.synthesizedString,
            irContext.symbols.defaultConstructorMarker.defaultType.makeNullable(),
            IrDeclarationOrigin.DEFAULT_CONSTRUCTOR_MARKER,
        )

        accessor.body = BirBlockBodyImpl(UNDEFINED_OFFSET, UNDEFINED_OFFSET).apply {
            statements.add(createDelegatingConstructorCall(accessor, source))
        }
        return accessor
    }

    private fun createDelegatingConstructorCall(accessor: BirFunction, target: BirConstructor): BirDelegatingConstructorCall =
        BirDelegatingConstructorCallImpl(
            UNDEFINED_OFFSET, UNDEFINED_OFFSET,
            irBuiltIns.unitType,
            target.symbol, target.parentAsClass.typeParameters.size + target.typeParameters.size
        ).also {
            copyAllParamsToArgs(it, accessor)
        }

    private fun BirSimpleFunction.makeSimpleFunctionAccessor(
        superQualifierSymbol: BirClassSymbol?,
        parent: BirDeclarationParent,
        scopes: List<ScopeWithIr>,
    ): BirSimpleFunction {
        val source = this
        val irParent = session.irOf(parent) as IrDeclarationParent
        val accessor = newBirFunction(
            startOffset = parent.startOffset,
            endOffset = parent.startOffset,
            origin = IrDeclarationOrigin.SYNTHETIC_ACCESSOR,
            name = queries.functionName(context.ir(source), superQualifierSymbol?.irSymbol(), scopes),
            returnType = source.returnType,
            visibility = DescriptorVisibilities.PUBLIC,
            modality = queries.modalityIn(irParent),
            isSuspend = source.isSuspend, // synthetic accessors of suspend functions are handled in codegen
        )
        accessor.parent = parent
        session.copyAttributes(accessor, source)
        accessor.copyTypeParametersFrom(source, IrDeclarationOrigin.SYNTHETIC_ACCESSOR)
        val typeParameterMapping = source.typeParameters.zip(accessor.typeParameters).toMap()
        accessor.copyValueParametersToStatic(
            source, IrDeclarationOrigin.SYNTHETIC_ACCESSOR, (parent as? BirClass)?.defaultType, typeParameterMapping
        )
        accessor.encodeInlineClassIntoReceiverNames(source)
        accessor.returnType = source.returnType.remapTypeParameters(source, accessor, typeParameterMapping)

        accessor.body = BirBlockBodyImpl(accessor.startOffset, accessor.startOffset).apply {
            statements.add(
                BirReturnImpl(
                    accessor.startOffset, accessor.endOffset,
                    irBuiltIns.nothingType,
                    accessor.symbol,
                    createSimpleFunctionCall(accessor, source, superQualifierSymbol)
                )
            )
        }
        return accessor
    }

    // The static accessor renames the receivers, so it gets the encoded inline class of the receivers of the source
    private fun BirFunction.encodeInlineClassIntoReceiverNames(source: BirFunction) {
        for ([sourceParameter, parameter] in source.parameters.zip(parameters)) {
            if (sourceParameter.kind != IrParameterKind.DispatchReceiver && sourceParameter.kind != IrParameterKind.ExtensionReceiver) continue
            if (ValueClassParameterNames.decodeValueClassParameterNameOrNull(parameter.name.asString()) != null) continue
            val decoded = ValueClassParameterNames.decodeValueClassParameterNameOrNull(sourceParameter.name.asString())
            if (decoded != null) {
                parameter.name = Name.identifier(ValueClassParameterNames.encode(decoded.classFqName, parameter.name.asString()))
            } else if (sourceParameter.name.isSpecial && !parameter.name.isSpecial &&
                parameter.type.holdsUnderlyingInlineClassValue(irContext)
            ) {
                parameter.name = parameter.name.withValueClassParameterName(parameter.type.erasedUpperBound)
            }
        }
    }

    private fun createSimpleFunctionCall(accessor: BirFunction, target: BirSimpleFunction, superQualifierSymbol: BirClassSymbol?) =
        BirCallImpl(
            accessor.startOffset,
            accessor.endOffset,
            accessor.returnType,
            target.symbol,
            superQualifierSymbol = superQualifierSymbol
        ).also {
            copyAllParamsToArgs(it, accessor)
        }

    fun getSyntheticGetter(expression: BirGetField): BirSimpleFunction {
        val [field, parent] = extractFieldAndParent(expression)
        return SyntheticAccessorGenerator.getOrPutGetterAccessor(
            session.irIdentityOf(field) as IrField, session.irIdentityOf(parent) as IrDeclarationParent, expression.superQualifierSymbol?.irSymbol()
        ) {
            session.irIdentityOf(makeGetterAccessor(field, parent, expression.superQualifierSymbol)) as IrSimpleFunction
        }.bir()
    }

    private fun makeGetterAccessor(field: BirField, parent: BirDeclarationParent, superQualifierSymbol: BirClassSymbol?): BirSimpleFunction {
        val accessor = newBirFunction(
            startOffset = parent.startOffset,
            endOffset = parent.startOffset,
            origin = IrDeclarationOrigin.SYNTHETIC_ACCESSOR,
            name = queries.getterName(session.irOf(field) as IrField, superQualifierSymbol?.irSymbol()),
            returnType = field.type,
        )
        accessor.parent = parent

        if (!field.isStatic) {
            // Accessors are always to one's own fields.
            accessor.addValueParameter("\$this", (parent as BirClass).defaultType, IrDeclarationOrigin.SYNTHETIC_ACCESSOR)
        }

        val maybeDispatchReceiver =
            if (field.isStatic) null
            else accessor.parameters[0].let { BirGetValueImpl(accessor.startOffset, accessor.endOffset, it.type, it.symbol) }
        val getField = BirGetFieldImpl(
            accessor.startOffset, accessor.endOffset,
            field.symbol,
            field.type,
            maybeDispatchReceiver,
            superQualifierSymbol = superQualifierSymbol
        )
        accessor.body = BirBlockBodyImpl(accessor.startOffset, accessor.endOffset).apply {
            statements.add(BirReturnImpl(accessor.startOffset, accessor.endOffset, irBuiltIns.nothingType, accessor.symbol, getField))
        }
        return accessor
    }

    fun getSyntheticSetter(expression: BirSetField): BirSimpleFunction {
        val [field, parent] = extractFieldAndParent(expression)
        return SyntheticAccessorGenerator.getOrPutSetterAccessor(
            session.irIdentityOf(field) as IrField, session.irIdentityOf(parent) as IrDeclarationParent, expression.superQualifierSymbol?.irSymbol()
        ) {
            session.irIdentityOf(makeSetterAccessor(field, parent, expression.superQualifierSymbol)) as IrSimpleFunction
        }.bir()
    }

    private fun makeSetterAccessor(field: BirField, parent: BirDeclarationParent, superQualifierSymbol: BirClassSymbol?): BirSimpleFunction {
        val accessor = newBirFunction(
            startOffset = parent.startOffset,
            endOffset = parent.startOffset,
            origin = IrDeclarationOrigin.SYNTHETIC_ACCESSOR,
            name = queries.setterName(session.irOf(field) as IrField, superQualifierSymbol?.irSymbol()),
            returnType = irBuiltIns.unitType,
        )
        accessor.parent = parent

        if (!field.isStatic) {
            // Accessors are always to one's own fields.
            accessor.addValueParameter("\$this", (parent as BirClass).defaultType, IrDeclarationOrigin.SYNTHETIC_ACCESSOR)
        }

        accessor.addValueParameter("<set-?>", field.type, IrDeclarationOrigin.SYNTHETIC_ACCESSOR)

        val maybeDispatchReceiver =
            if (field.isStatic) null
            else accessor.parameters[0].let { BirGetValueImpl(accessor.startOffset, accessor.endOffset, it.type, it.symbol) }
        val value = accessor.parameters[if (field.isStatic) 0 else 1].let {
            BirGetValueImpl(accessor.startOffset, accessor.endOffset, it.type, it.symbol)
        }
        val setField = BirSetFieldImpl(
            accessor.startOffset, accessor.endOffset,
            field.symbol,
            maybeDispatchReceiver,
            value,
            irBuiltIns.unitType,
            superQualifierSymbol = superQualifierSymbol
        )
        accessor.body = BirBlockBodyImpl(accessor.startOffset, accessor.endOffset).apply {
            statements.add(BirReturnImpl(accessor.startOffset, accessor.endOffset, irBuiltIns.nothingType, accessor.symbol, setField))
        }
        return accessor
    }

    private fun extractFieldAndParent(expression: BirFieldAccessExpression): Pair<BirField, BirDeclarationParent> {
        val dispatchReceiverClassSymbol = expression.receiver?.type?.classifierOrNull as? IrClassSymbol
        val field = expression.symbol.owner
        val irField = session.irOf(field) as IrField
        val irParent = queries.parentOf(irField, dispatchReceiverClassSymbol?.owner ?: irField.parent, irScopes(expression))
        return field to irParent.bir<BirDeclarationParent>()
    }

    private fun copyAllParamsToArgs(call: BirFunctionAccessExpression, syntheticFunction: BirFunction) {
        val allTypeParameters =
            if (syntheticFunction is BirConstructor) syntheticFunction.parentAsClass.typeParameters + syntheticFunction.typeParameters
            else syntheticFunction.typeParameters
        var typeArgumentIndex = 0
        for (param in allTypeParameters) {
            if (param.origin == IrDeclarationOrigin.SYNTHETIC_ACCESSOR_CAPTURED_TYPE_PARAMETER) continue
            call.typeArguments[typeArgumentIndex++] = param.irSymbolOwner().defaultType
        }

        val delegateTo = call.symbol.owner
        for (index in delegateTo.parameters.indices) {
            val parameter = syntheticFunction.parameters[index]
            call.arguments[index] = BirGetValueImpl(UNDEFINED_OFFSET, UNDEFINED_OFFSET, parameter.type, parameter.symbol)
        }
    }

    /**
     * Produces a call to the synthetic accessor [accessor] to replace the call expression [oldExpression].
     */
    fun modifyFunctionAccessExpression(oldExpression: BirFunctionAccessExpression, accessor: BirFunction): BirFunctionAccessExpression {
        val newExpression: BirFunctionAccessExpression = when {
            oldExpression is BirDelegatingConstructorCall -> {
                accessor as BirConstructor
                BirDelegatingConstructorCallImpl(
                    oldExpression.startOffset, oldExpression.endOffset,
                    irBuiltIns.unitType,
                    accessor.symbol, accessor.parentAsClass.typeParameters.size + accessor.typeParameters.size
                )
            }
            oldExpression is BirEnumConstructorCall -> error("Generating synthetic accessors for IrEnumConstructorCall is not supported")
            accessor is BirConstructor -> BirConstructorCallImpl(
                oldExpression.startOffset, oldExpression.endOffset,
                oldExpression.type,
                accessor.symbol,
                accessor.parentAsClass.typeParameters.size + accessor.typeParameters.size,
                accessor.typeParameters.size,
            )
            else -> BirCallImpl(
                oldExpression.startOffset, oldExpression.endOffset,
                oldExpression.type,
                accessor as BirSimpleFunction,
                origin = oldExpression.origin
            )
        }

        for (i in oldExpression.typeArguments.indices) {
            newExpression.typeArguments[i] = oldExpression.typeArguments[i]
        }
        val newExpressionArguments = if (accessor is BirConstructor) {
            oldExpression.arguments.toList() + createAccessorMarkerArgument()
        } else {
            oldExpression.arguments.toList()
        }
        newExpression.arguments.clear()
        newExpression.arguments.addAll(newExpressionArguments)
        return newExpression
    }

    private fun createAccessorMarkerArgument(): BirConst =
        BirConstImpl(
            UNDEFINED_OFFSET, UNDEFINED_OFFSET, irContext.symbols.defaultConstructorMarker.defaultType.makeNullable(), IrConstKind.Null, null
        )

    /**
     * Produces a call to the synthetic accessor [accessor] to replace the field read expression [oldExpression].
     */
    fun modifyGetterExpression(oldExpression: BirGetField, accessor: BirSimpleFunction): BirCall {
        val call = BirCallImpl(
            oldExpression.startOffset, oldExpression.endOffset,
            oldExpression.type,
            accessor.symbol, 0,
            oldExpression.origin
        )
        oldExpression.receiver?.let {
            call.arguments[0] = it
        }
        return call
    }

    /**
     * Produces a call to the synthetic accessor [accessor] to replace the field write expression [oldExpression].
     */
    fun modifySetterExpression(oldExpression: BirSetField, accessor: BirSimpleFunction): BirCall {
        val call = BirCallImpl(
            oldExpression.startOffset, oldExpression.endOffset,
            oldExpression.type,
            accessor.symbol, 0,
            oldExpression.origin
        )
        val receiver = oldExpression.receiver
        if (receiver != null) {
            call.arguments[0] = receiver
            call.arguments[1] = oldExpression.value
        } else {
            call.arguments[0] = oldExpression.value
        }
        return call
    }

    private fun createSyntheticConstructorAccessor(declaration: BirConstructor): BirConstructor =
        declaration.makeConstructorAccessor(JvmLoweredDeclarationOrigin.SYNTHETIC_ACCESSOR_FOR_HIDDEN_CONSTRUCTOR).also { accessor ->
            if (declaration.parentAsClass.modality != Modality.SEALED) {
                // The metadata and the annotations of a hidden constructor go to its accessor.
                if (declaration.metadata != null) {
                    accessor.metadata = declaration.metadata
                    declaration.metadata = null
                }
                // @JvmExposeBoxed marks the exposed constructor, not the constructor with a marker
                accessor.annotations += declaration.annotations.withoutJvmExposeBoxedAnnotation()
                if (!(session.irOf(declaration) as IrConstructor).isExposedByMakingPublic()) {
                    declaration.annotations = emptyList()
                    declaration.parameters.forEach { it.annotations = emptyList() }
                }
            }
        }

    fun isOrShouldBeHiddenSinceHasMangledParams(constructor: BirConstructor): Boolean =
        queries.isOrShouldBeHiddenSinceHasMangledParams(session.irOf(constructor) as IrConstructor)

    fun shouldBecomeAccessorOfConstructorWithBoxingMarker(constructor: BirConstructor): Boolean =
        queries.shouldBecomeAccessorOfConstructorWithBoxingMarker(session.irOf(constructor) as IrConstructor)

    fun isOrShouldBeHiddenAsSealedClassConstructor(constructor: BirConstructor): Boolean =
        queries.isOrShouldBeHiddenAsSealedClassConstructor(session.irOf(constructor) as IrConstructor)

    fun moveBodyToConstructorWithBoxingMarker(declaration: BirConstructor): BirConstructor {
        val constructor = newBirConstructor(declaration.origin, returnType = declaration.returnType)
        constructor.updateFrom(declaration)
        constructor.visibility = DescriptorVisibilities.PRIVATE
        constructor.isPrimary = false
        constructor.parent = declaration.parent
        constructor.copyParametersFrom(declaration)
        constructor.parameters.forEach { it.annotations = emptyList() }
        constructor.body = declaration.moveBodyTo(constructor)

        val delegatingCall = createDelegatingConstructorCall(declaration, constructor)
        constructor.addValueParameter(
            "boxing_marker".synthesizedString,
            irContext.symbols.boxingConstructorMarkerClass.defaultType.makeNullable(),
            IrDeclarationOrigin.DEFAULT_CONSTRUCTOR_MARKER,
        )
        delegatingCall.arguments.add(BirConstImpl(UNDEFINED_OFFSET, UNDEFINED_OFFSET, irBuiltIns.nothingNType, IrConstKind.Null, null))
        declaration.body = BirBlockBodyImpl(UNDEFINED_OFFSET, UNDEFINED_OFFSET).apply { statements.add(delegatingCall) }
        declaration.origin = JvmLoweredDeclarationOrigin.SYNTHETIC_ACCESSOR_FOR_HIDDEN_CONSTRUCTOR
        // Checks its parameters for null like a hidden constructor (KT-53492)
        constructor.hiddenConstructorMangledParams = declaration
        return constructor
    }

    fun getSyntheticConstructorWithMangledParams(declaration: BirConstructor): BirConstructor =
        declaration.hiddenConstructorMangledParams ?: createSyntheticConstructorAccessor(declaration).also {
            declaration.hiddenConstructorMangledParams = it
        }

    fun getSyntheticConstructorOfSealedClass(declaration: BirConstructor): BirConstructor =
        declaration.hiddenConstructorOfSealedClass ?: createSyntheticConstructorAccessor(declaration).also {
            declaration.hiddenConstructorOfSealedClass = it
        }
}

/**
 * `SyntheticAccessorLowering` on BIR. The expressions that may need an accessor and the constructors come from the index
 * and are visited in the order of the tree, which is the order the IR lowering creates the accessors in.
 */
internal class BirSyntheticAccessorLowering(context: BirJvmContext) : BirLoweringPhase(context) {
    override val replaces: String get() = "SyntheticAccessorLowering"

    private val irContext = context.irContext

    private val candidates = BirIndexKey<BirElement>(
        replaces,
        listOf(
            BirFunctionAccessExpression::class.java,
            BirFieldAccessExpression::class.java,
            BirRawFunctionReference::class.java,
            BirConstructor::class.java,
        ),
        readsReferencedDeclarations = true,
    ) { element ->
        when (element) {
            is BirFunctionAccessExpression -> {
                val callee = element.symbol.owner
                // Everything else is accessible whatever the scope is.
                callee is BirConstructor || !callee.isJvmPublic() || element is BirCall && element.superQualifierSymbol != null ||
                        (callee as BirElementBase).sourceIr === irContext.symbols.jvmIndyIntrinsic.owner
            }
            is BirFieldAccessExpression -> !element.symbol.owner.isJvmPublic()
            is BirRawFunctionReference -> element.symbol.owner is BirConstructor
            else -> true
        }
    }.also { context.keys += it }

    private val inlineCallsAndFunctions = inlineScopeKey()

    private fun BirDeclarationWithVisibility.isJvmPublic(): Boolean =
        AsmUtil.getVisibilityAccessFlag(visibility.delegate) == Opcodes.ACC_PUBLIC

    override fun lower(file: BirFile) {
        if (!session.mayHaveAny(candidates)) return
        Lowering(file).run()
    }

    private inner class Lowering(private val file: BirFile) {
        private val pendingAccessorsToAdd = LinkedHashSet<BirFunction>()
        private val accessorGenerator = BirSyntheticAccessorGenerator(context)
        private val inlineScopeResolver = BirInlineScopeResolver(context, inlineCallsAndFunctions)

        fun run() {
            session.traverseInTreeOrder(
                candidates,
                enter = { element ->
                    when (element) {
                        is BirFunctionAccessExpression -> visitFunctionAccess(element)
                        is BirGetField -> visitGetField(element)
                        is BirSetField -> visitSetField(element)
                        is BirRawFunctionReference -> visitRawFunctionReference(element)
                        is BirConstructor -> visitConstructor(element)
                        else -> {}
                    }
                    true
                },
                exit = { element ->
                    // After the body is lowered, so that the new delegating call is not redirected
                    if (element is BirConstructor && accessorGenerator.shouldBecomeAccessorOfConstructorWithBoxingMarker(element)) {
                        accessorGenerator.moveBodyToConstructorWithBoxingMarker(element).save()
                    }
                },
            )
            for (accessor in pendingAccessorsToAdd) {
                (accessor.parent as BirDeclarationContainer).declarations.add(accessor)
            }
        }

        private fun <T : BirFunction> T.save(): T {
            if (fileOrNull() === file) {
                pendingAccessorsToAdd += this
            }
            return this
        }

        private fun BirDeclaration.fileOrNull(): BirFile? {
            var current: BirDeclarationParent = parent
            while (true) {
                current = when (current) {
                    is BirFile -> return current
                    is BirDeclaration -> current.parent
                    else -> return null
                }
            }
        }

        private fun BirSymbol.isAccessible(at: BirElement, withSuper: Boolean, thisObjReference: IrClassSymbol?): Boolean {
            val declarationRaw = owner as BirDeclarationWithVisibility

            // Enum entry constructors are generated as package-private and are accessed only from corresponding enum class
            if (declarationRaw is BirConstructor && declarationRaw.parentAsClass.kind == ClassKind.ENUM_ENTRY) return true

            // Public declarations are already accessible. However, `super` calls are subclass-only.
            if (declarationRaw.isJvmPublic() && !withSuper) return true

            val irSymbol = (session.irOf(declarationRaw) as IrSymbolOwner).symbol
            return with(SyntheticAccessorLowering) {
                irSymbol.isAccessible(irContext, withSuper, thisObjReference, fromOtherClassLoader = false) {
                    inlineScopeResolver.findContainer(currentScopeOf(at))?.let { session.irOf(it) as IrDeclarationContainer }
                }
            }
        }

        private fun visitFunctionAccess(expression: BirFunctionAccessExpression) {
            if (expression.usesDefaultArguments()) return

            val callee = expression.symbol.owner
            val withSuper = (expression as? BirCall)?.superQualifierSymbol != null
            val thisSymbol = (expression as? BirCall)?.dispatchReceiver?.type?.classifierOrNull as? IrClassSymbol

            if (expression is BirCall && handleIndyIntrinsic(expression, thisSymbol)) return

            val accessor = when {
                callee is BirConstructor && accessorGenerator.isOrShouldBeHiddenAsSealedClassConstructor(callee) ->
                    accessorGenerator.getSyntheticConstructorOfSealedClass(callee)
                callee is BirConstructor && accessorGenerator.isOrShouldBeHiddenSinceHasMangledParams(callee) ->
                    accessorGenerator.getSyntheticConstructorWithMangledParams(callee)
                !expression.symbol.isAccessible(expression, withSuper, thisSymbol) ->
                    accessorGenerator.getSyntheticFunctionAccessor(expression).save()
                else -> return
            }
            val newExpression = accessorGenerator.modifyFunctionAccessExpression(expression, accessor)
            expression.replaceWith(newExpression)
        }

        private fun BirFunctionAccessExpression.usesDefaultArguments(): Boolean {
            val parameters = symbol.owner.parameters
            for (index in parameters.indices) {
                val parameter = parameters[index]
                if (arguments[index] == null && (parameter.varargElementType == null || parameter.defaultValue != null)) return true
            }
            return false
        }

        private fun getLambdaMetafactoryIndyImplFunctionRefOrNull(call: BirCall): BirRawFunctionReference? {
            val symbols = irContext.symbols
            if ((call.symbol as BirElementBase).sourceIr !== symbols.jvmIndyIntrinsic.owner) return null
            val bootstrapMethodHandle = call.arguments.getOrNull(1) as? BirCall ?: return null
            if ((bootstrapMethodHandle.symbol as BirElementBase).sourceIr !== symbols.jvmMethodHandle.owner) return null
            val owner = bootstrapMethodHandle.arguments.getOrNull(1) as? BirConst ?: return null
            if (owner.kind != IrConstKind.String) return null
            if (owner.value != IndyLambdaMetafactoryLowering.jdkMetafactoryHandle.owner &&
                owner.value != IndyLambdaMetafactoryLowering.jdkAltMetafactoryHandle.owner
            ) return null
            return (call.arguments[2] as BirVararg).elements[1] as BirRawFunctionReference
        }

        private fun handleIndyIntrinsic(call: BirCall, thisSymbol: IrClassSymbol?): Boolean {
            val implFunctionRef = getLambdaMetafactoryIndyImplFunctionRefOrNull(call) ?: return false
            val implFunction = implFunctionRef.symbol.owner

            if (implFunction.isAccessibleFromSyntheticProxy(call, thisSymbol)) return true

            val accessor = accessorGenerator.getSyntheticFunctionAccessor(implFunction, call).save()
            implFunctionRef.symbol = accessor.symbol
            return true
        }

        private fun BirFunction.isAccessibleFromSyntheticProxy(at: BirElement, thisSymbol: IrClassSymbol?): Boolean {
            if (!symbol.isAccessible(at, false, thisSymbol)) return false

            if (visibility != DescriptorVisibilities.PROTECTED && visibility != JavaDescriptorVisibilities.PROTECTED_STATIC_VISIBILITY) {
                return true
            }

            // A protected member is accessible from a synthetic proxy class (created by LambdaMetafactory)
            // if it belongs to the current class.
            return inlineScopeResolver.findContainer(currentScopeOf(at)) === parentAsClass
        }

        private fun visitGetField(expression: BirGetField) {
            val dispatchReceiverClassSymbol = expression.receiver?.type?.classifierOrNull as? IrClassSymbol
            if (expression.symbol.isAccessible(expression, withSuper = false, dispatchReceiverClassSymbol)) return

            val accessor = accessorGenerator.getSyntheticGetter(expression).save()
            val call = accessorGenerator.modifyGetterExpression(expression, accessor)
            expression.replaceWith(call)
        }

        private fun visitSetField(expression: BirSetField) {
            // FE accepts code that assigns to a val of this or other class if it happens in unreachable code (KT-35565).
            // Assume that 'val' property with a backing field can never be initialized from a context that requires synthetic accessor.
            val correspondingProperty = expression.symbol.owner.correspondingPropertySymbol?.owner
            if (correspondingProperty != null && !correspondingProperty.isVar) return

            val dispatchReceiverClassSymbol = expression.receiver?.type?.classifierOrNull as? IrClassSymbol
            if (expression.symbol.isAccessible(expression, false, dispatchReceiverClassSymbol)) return

            val accessor = accessorGenerator.getSyntheticSetter(expression).save()
            val call = accessorGenerator.modifySetterExpression(expression, accessor)
            expression.replaceWith(call)
        }

        private fun visitRawFunctionReference(expression: BirRawFunctionReference) {
            val function = expression.symbol.owner
            if (function is BirConstructor) {
                val generatedAccessor = when {
                    accessorGenerator.isOrShouldBeHiddenSinceHasMangledParams(function) ->
                        accessorGenerator.getSyntheticConstructorWithMangledParams(function)
                    accessorGenerator.isOrShouldBeHiddenAsSealedClassConstructor(function) ->
                        accessorGenerator.getSyntheticConstructorOfSealedClass(function)
                    else -> return
                }
                expression.symbol = generatedAccessor.symbol
            }
        }

        private fun visitConstructor(declaration: BirConstructor) {
            when {
                accessorGenerator.isOrShouldBeHiddenSinceHasMangledParams(declaration) -> {
                    accessorGenerator.getSyntheticConstructorWithMangledParams(declaration).save()
                    // A constructor exposed by making it public has to stay public for Java callers.
                    // Its accessor is generated for binary compatibility.
                    if (!(session.irOf(declaration) as IrConstructor).isExposedByMakingPublic()) {
                        declaration.visibility = DescriptorVisibilities.PRIVATE
                    }
                }
                accessorGenerator.isOrShouldBeHiddenAsSealedClassConstructor(declaration) -> {
                    accessorGenerator.getSyntheticConstructorOfSealedClass(declaration).save()
                    declaration.visibility = DescriptorVisibilities.PRIVATE
                }
            }
        }
    }
}
