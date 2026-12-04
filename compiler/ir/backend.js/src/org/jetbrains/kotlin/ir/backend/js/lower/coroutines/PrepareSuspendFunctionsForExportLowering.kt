/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.backend.js.lower.coroutines

import org.jetbrains.kotlin.backend.common.BodyLoweringPass
import org.jetbrains.kotlin.backend.common.DeclarationTransformer
import org.jetbrains.kotlin.backend.common.compilationException
import org.jetbrains.kotlin.backend.common.lower.createIrBuilder
import org.jetbrains.kotlin.backend.common.lower.irBlockBody
import org.jetbrains.kotlin.backend.common.phaser.PhasePrerequisites
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.UNDEFINED_OFFSET
import org.jetbrains.kotlin.ir.backend.js.JsIrBackendContext
import org.jetbrains.kotlin.ir.backend.js.JsLoweredDeclarationOrigin
import org.jetbrains.kotlin.ir.backend.js.ir.JsIrBuilder
import org.jetbrains.kotlin.ir.backend.js.ir.excludeFromJsExport
import org.jetbrains.kotlin.ir.backend.js.ir.isExported
import org.jetbrains.kotlin.ir.backend.js.lower.PrepareExportedDefaultImplementationsLowering
import org.jetbrains.kotlin.ir.backend.js.lower.coroutines.PrepareSuspendFunctionsForExportLowering.Companion.EXPORTED_SUSPEND_FUNCTION_BRIDGE
import org.jetbrains.kotlin.ir.backend.js.lower.coroutines.PrepareSuspendFunctionsForExportLowering.Companion.PROMISIFIED_MEMBER_WRAPPER
import org.jetbrains.kotlin.ir.backend.js.lower.coroutines.PrepareSuspendFunctionsForExportLowering.Companion.bridgeFunction
import org.jetbrains.kotlin.ir.backend.js.lower.coroutines.PrepareSuspendFunctionsForExportLowering.Companion.virtualBridgeFunction
import org.jetbrains.kotlin.ir.backend.js.utils.*
import org.jetbrains.kotlin.ir.builders.*
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.IrBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.defaultType
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.js.config.compileLambdasAsEs6ArrowFunctions
import org.jetbrains.kotlin.name.JsStandardClassIds
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames
import org.jetbrains.kotlin.utils.addToStdlib.runIf
import org.jetbrains.kotlin.utils.compactIfPossible
import org.jetbrains.kotlin.utils.memoryOptimizedPlus

/**
 * The lowering generates a few functions from the original exported suspend functions
 * to be used both from Kotlin and JS sides with minimal performance overhead.
 *
 * It works both with top-level suspend functions and with member suspend functions.
 *
 * For the top-level suspend functions we generate only one additional function supposed to be used only from the JS side.
 * As an example:
 *
 * **Before the transformation:**
 * ```kotlin
 * @JsExport
 * suspend fun foo(a: Int, b: String): String { ... }
 * ```
 *
 * **After the transformation:**
 * ```kotlin
 * @JsExport.Ignore
 * suspend fun foo(a: Int, b: String): String { ... }
 *
 * @JsExport
 * @JsName("foo")
 * fun foo$promisified(a: Int, b: String): Promise<String> =
 *     kotlin.coroutines.promisify { foo(a, b) }
 * ```
 *
 * For member functions it's a little bit more complicated because we have to take into account that they could be overridden from the JS side.
 * To support the overriding, we introduce two more helper methods.
 *
 * **Before the transformation:**
 * ```kotlin
 * @JsExport
 * open class SomeClass {
 *   open suspend fun foo(a: Int, b: String): String { ... }
 * }
 * ```
 *
 * **After the transformation:**
 * ```kotlin
 * @JsExport
 * open class SomeClass {
 *   @JsName("foo")
 *   // This function is used from the JS side and is supposed to be overridden from the JS side
 *   fun foo$promisified(a: Int, b: String): Promise<String> =
 *       kotlin.coroutines.promisify { this.foo(a, b) }
 *
 *   @JsExport.Ignore
 *   // This function is supposed to be overridden from the Kotlin side
 *   suspend fun foo(a: Int, b: String): String { ... }
 *
 *   @JsExport.Ignore
 *   // This function is used on the call side
 *   suspend fun foo$suspendBridge(a: Int, b: String): String =
 *     if (this.foo === SomeClass.prototype.foo) {
 *       this.foo(a, b)
 *     } else {
 *       kotlin.coroutines.await(this.foo$promisified(a, b))
 *     }
 * }
 * ```
 *
 * Such a trick with the 3 functions helps us to call the original function instead of the promisified variant as long as the function
 * is not overridden from the JS side and also makes sure we don't recompile each child class if the body of the exported function
 * is changed.
 *
 * For abstract members and members of interfaces (including those with default implementations), however, it requires one extra bridge,
 * since we don't know on which side the first implementor of an interface is (on the TypeScript side, or on the Kotlin side),
 * so for such a case:
 * ```kotlin
 * @JsExport
 * interface SomeInterface {
 *   suspend fun foo(a: Int, b: String): String
 * }
 * ```
 *
 * We generate the following bridge functions:
 * ```kotlin
 * @JsExport
 * interface SomeInterface {
 *   suspend fun foo(a: Int, b: String): String
 *
 *   @JsName("foo")
 *   // This function to be implemented on the JS side
 *   fun foo$promisified(a: Int, b: String): Promise<String>
 *
 *   @JsExport.Ignore
 *   // This function is supposed to be implemented on the Kotlin side
 *   suspend fun foo(a: Int, b: String): String
 *
 *   @JsExport.Ignore
 *   // This function is used on the implementation call side, and should be added for each implementation on the Kotlin side
 *   suspend fun foo$suspendBridge(a: Int, b: String): String
 *
 *   @JsExport.Ignore
 *   // This function is used on the call side, if the dispatch receiver is an interface, and it has default implementation
 *   suspend fun foo$virtualSuspendBridge(a: Int, b: String): String =
 *     if (jsTypeOf(this.foo$suspendBridge) === "function") {
 *          // If the implementor is a Kotlin class or its inheritor
 *          this.foo$suspendBridge(a, b)
 *     } else {
 *          // If the implementor is a JavaScript class or its inheritor
 *          kotlin.coroutines.await(this.foo$promisified(a, b))
 *     }
 * }
 * ```
 *
 */
@PhasePrerequisites(PrepareExportedDefaultImplementationsLowering::class)
internal class PrepareSuspendFunctionsForExportLowering(private val context: JsIrBackendContext) : DeclarationTransformer {
    companion object {
        private const val PROMISIFIED_WRAPPER_SUFFIX = "\$promisified"
        private const val EXPORTED_SUSPEND_FUNCTION_BRIDGE_SUFFIX = "\$suspendBridge"
        private const val EXPORTED_VIRTUAL_SUSPEND_FUNCTION_BRIDGE_SUFFIX = "\$virtualSuspendBridge"

        val PROMISIFIED_MEMBER_WRAPPER: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
        val EXPORTED_SUSPEND_FUNCTION_BRIDGE: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
        val EXPORTED_SUSPEND_FUNCTION_BRIDGE_PARAMETER_WITH_DEFAULT: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular

        var IrFunction.bridgeFunction: IrSimpleFunction? by irAttribute(copyByDefault = false)
        var IrFunction.virtualBridgeFunction: IrSimpleFunction? by irAttribute(copyByDefault = false)
        var IrFunction.promisifiedWrapperFunction: IrSimpleFunction? by irAttribute(copyByDefault = true)
    }

    private val dynamicType = context.dynamicType
    private val promiseClass = context.symbols.promiseClassSymbol
    private val jsNameAnnotation = context.symbols.jsNameAnnotationSymbol.owner.constructors.single()
    private val jsExportAnnotation = context.symbols.jsExportAnnotationSymbol.owner.constructors.single()
    private val awaitFunctionSymbol = context.symbols.awaitFunctionSymbol
    private val jsClassFunctionSymbol = context.symbols.jsClass
    private val jsEqeqeqFunctionSymbol = context.symbols.jsEqeqeq
    private val promisifyFunctionSymbol = context.symbols.promisifyFunctionSymbol
    private val jsPrototypeFunctionSymbol = context.symbols.jsPrototypeOfSymbol
    private val jsIsFunction = context.symbols.jsIsFunction
    private val jsMethodReference = context.symbols.jsMethodReference
    private val suspendFunctionClassSymbol = context.irBuiltIns.suspendFunctionN(0).symbol

    private val IrOverridableDeclaration<*>.isAbstractOrInterfaceMethod: Boolean
        get() = modality == Modality.ABSTRACT || parentClassOrNull?.isInterface == true

    private val <T : IrOverridableDeclaration<*>> T.originallyExportedMember: T?
        get() = when {
            overriddenSymbols.isEmpty() -> runIf(isExported(context)) { this }
            else -> overriddenSymbols.firstNotNullOfOrNull {
                @Suppress("UNCHECKED_CAST")
                (it.owner as T).originallyExportedMember
            }
        }

    override fun transformFlat(declaration: IrDeclaration): List<IrDeclaration>? {
        val isExportedJsStaticWithIgnoredCompanion by lazy(LazyThreadSafetyMode.NONE) {
            declaration.isJsStaticDeclaration() &&
                    declaration.parentClassOrNull?.let { it.isCompanion && it.isJsExportIgnore() } == true &&
                    declaration.parentAsClass.parentClassOrNull?.isExported(context) == true
        }

        return when {
            declaration !is IrSimpleFunction || !declaration.isSuspend -> null
            declaration.isTopLevel || declaration.isStatic || isExportedJsStaticWithIgnoredCompanion -> runIf(
                isExportedJsStaticWithIgnoredCompanion || declaration.isExported(context)
            ) {
                val promisifiedWrapperFunction = generatePromisifiedWrapper(declaration)
                    .also { declaration.promisifiedWrapperFunction = it }

                listOf(promisifiedWrapperFunction, declaration)
            }
            else -> {
                val originallyExportedSuspendMemberFunction = declaration.originallyExportedMember ?: return null
                val originalMemberIsAbstractOrInterfaceMethod = originallyExportedSuspendMemberFunction.isAbstractOrInterfaceMethod

                val promisifiedWrapperFunction = originallyExportedSuspendMemberFunction.promisifiedWrapperFunction
                    ?: generatePromisifiedWrapper(originallyExportedSuspendMemberFunction)
                        .also { originallyExportedSuspendMemberFunction.promisifiedWrapperFunction = it }

                val implementationBridgeFunction = originallyExportedSuspendMemberFunction.bridgeFunction
                    ?: generateImplementorBridgeFunction(
                        originallyExportedSuspendMemberFunction,
                        promisifiedWrapperFunction,
                        originalMemberIsAbstractOrInterfaceMethod
                    ).also { originallyExportedSuspendMemberFunction.bridgeFunction = it }

                val virtualBridgeFunction = runIf(originalMemberIsAbstractOrInterfaceMethod) {
                    originallyExportedSuspendMemberFunction.virtualBridgeFunction
                        ?: generateVirtualBridgeFunction(
                            originallyExportedSuspendMemberFunction,
                            promisifiedWrapperFunction,
                            implementationBridgeFunction
                        ).also { originallyExportedSuspendMemberFunction.virtualBridgeFunction = it }
                }

                if (originallyExportedSuspendMemberFunction === declaration)
                    return listOfNotNull(declaration, promisifiedWrapperFunction, implementationBridgeFunction, virtualBridgeFunction)

                val currentDeclarationParent = declaration.parentAsClass
                val currentDeclarationIsAbstractOrInterfaceMethod =
                    declaration.modality == Modality.ABSTRACT || currentDeclarationParent.isInterface

                declaration.bridgeFunction = implementationBridgeFunction
                declaration.promisifiedWrapperFunction = promisifiedWrapperFunction

                if (currentDeclarationIsAbstractOrInterfaceMethod) {
                    declaration.virtualBridgeFunction = virtualBridgeFunction
                }

                when {
                    // For the first class in the class hierarchy that overrides an abstract suspend function,
                    // or a suspend function defined in an exported interface,
                    // we should generate an implementation bridge containing the logic specific to this class.
                    // To minimize output, we could skip generating such bridge functions for non-interface suspend functions
                    // and the rest classes from the same class hierarchy, since the bridge will be inherited through a prototype chain
                    declaration.isMemberOfFirstClassOverridingTheOriginalDeclaration && !currentDeclarationIsAbstractOrInterfaceMethod -> listOf(
                        declaration,
                        generatePromisifiedWrapper(declaration, overriddenSymbols = listOf(promisifiedWrapperFunction.symbol)),
                        generateImplementorBridgeFunction(
                            declaration,
                            promisifiedWrapperFunction,
                            false,
                            overriddenSymbols = listOf(implementationBridgeFunction.symbol)
                        ),
                    )

                    // For real overrides of exported suspend member functions, we should generate a fake override of promisified wrapper
                    // since it could have different signature from the original suspend function. We need it only for TypeScript export,
                    // so this could be removed after migrating to Analysis API based TypeScript generation
                    currentDeclarationParent.isExported(context) && (declaration.isReal || declaration.doesOverrideImplementationFromNotExportedClass) ->
                        listOf(
                            declaration,
                            generatePromisifiedWrapper(
                                declaration,
                                isFakeOverride = true,
                                overriddenSymbols = listOf(promisifiedWrapperFunction.symbol)
                            )
                        )

                    else -> null
                }
            }
        }
    }

    private val IrOverridableDeclaration<IrSimpleFunctionSymbol>.isMemberOfFirstClassOverridingTheOriginalDeclaration: Boolean
        get() = overriddenSymbols.all { it.owner.isAbstractOrInterfaceMethod }

    private val IrOverridableDeclaration<IrSimpleFunctionSymbol>.doesOverrideImplementationFromNotExportedClass: Boolean
        get() = overriddenSymbols.all {
            val parentClass = it.owner.parentAsClass
            parentClass.isInterface || (!parentClass.isExported(context) && it.owner.doesOverrideImplementationFromNotExportedClass)
        }

    private fun generateVirtualBridgeFunction(
        originalFunc: IrSimpleFunction,
        promisifiedWrapperFunction: IrSimpleFunction,
        implementationBridge: IrSimpleFunction,
    ): IrSimpleFunction {
        val bridgeFunction = buildBridgeFunction(
            "${originalFunc.name}$EXPORTED_VIRTUAL_SUSPEND_FUNCTION_BRIDGE_SUFFIX",
            originalFunc,
            isStatic = true,
        )
        bridgeFunction.modality = Modality.FINAL
        bridgeFunction.body = context.createIrBuilder(bridgeFunction.symbol).irBlockBody(bridgeFunction) {
            val dispatchReceiverParameter = bridgeFunction.parameters.firstOrNull {
                it.origin == IrDeclarationOrigin.MOVED_DISPATCH_RECEIVER
            } ?: compilationException(
                "This function should be applied only to a function that previously had a dispatch receiver",
                bridgeFunction
            )

            val isFunctionImplementedOnKotlinSide = irCall(jsIsFunction).apply {
                arguments[0] = irCall(jsMethodReference).apply {
                    arguments[0] = irGet(dispatchReceiverParameter)
                    arguments[1] = JsIrBuilder.buildRawReference(implementationBridge.symbol, dynamicType)
                }
            }

            +irReturn(
                irIfThenElse(
                    bridgeFunction.returnType,
                    isFunctionImplementedOnKotlinSide,
                    irCallWithParametersOf(implementationBridge, bridgeFunction),
                    irCall(awaitFunctionSymbol).apply {
                        arguments[0] = irCallWithParametersOf(promisifiedWrapperFunction, bridgeFunction)
                    }
                )
            )
        }
        return bridgeFunction
    }

    private fun generateImplementorBridgeFunction(
        originalFunc: IrSimpleFunction,
        promisifiedWrapperFunction: IrSimpleFunction,
        isAbstractOrInterfaceMethod: Boolean,
        overriddenSymbols: List<IrSimpleFunctionSymbol> = emptyList()
    ): IrSimpleFunction {
        val bridgeFunction = buildBridgeFunction("${originalFunc.name}$EXPORTED_SUSPEND_FUNCTION_BRIDGE_SUFFIX", originalFunc)
        bridgeFunction.overriddenSymbols = overriddenSymbols

        if (isAbstractOrInterfaceMethod) {
            bridgeFunction.modality = Modality.ABSTRACT
            return bridgeFunction
        }
        bridgeFunction.modality = Modality.FINAL
        bridgeFunction.body = context.createIrBuilder(bridgeFunction.symbol).irBlockBody(bridgeFunction) {
            val originalName =
                promisifiedWrapperFunction.getJsName() ?: compilationException(
                    "Promisified wrapper function should contain at least one @JsName annotation",
                    promisifiedWrapperFunction
                )

            val dispatchReceiverParameter =
                bridgeFunction.dispatchReceiverParameter ?: compilationException(
                    "This function should be applied only to a member function",
                    bridgeFunction
                )

            val isExportedFunctionOverridden = irCall(jsEqeqeqFunctionSymbol).apply {
                arguments[0] = JsIrBuilder.buildDynamicMemberExpression(irGet(dispatchReceiverParameter), originalName, dynamicType)
                arguments[1] = JsIrBuilder.buildDynamicMemberExpression(
                    irCall(jsPrototypeFunctionSymbol).apply {
                        arguments[0] = irCall(jsClassFunctionSymbol).apply {
                            typeArguments[0] = dispatchReceiverParameter.type
                        }
                    },
                    originalName,
                    dynamicType
                )
            }

            +irReturn(
                irIfThenElse(
                    bridgeFunction.returnType,
                    isExportedFunctionOverridden,
                    irCallWithParametersOf(originalFunc, bridgeFunction),
                    irCall(awaitFunctionSymbol).apply {
                        arguments[0] = irCallWithParametersOf(promisifiedWrapperFunction, bridgeFunction)
                    }
                )
            )
        }
        return bridgeFunction
    }

    private fun buildBridgeFunction(
        name: String,
        originalFunc: IrSimpleFunction,
        isStatic: Boolean = false,
    ): IrSimpleFunction =
        context.irFactory.buildFun {
            updateFrom(originalFunc)
            this.name = Name.identifier(name)
            origin = EXPORTED_SUSPEND_FUNCTION_BRIDGE
            startOffset = UNDEFINED_OFFSET
            endOffset = UNDEFINED_OFFSET
        }.also { bridgeFunc ->
            if (isStatic) {
                bridgeFunc.copyFunctionSignatureAsStaticFrom(originalFunc)
            } else {
                bridgeFunc.copyFunctionSignatureFrom(originalFunc)
            }

            bridgeFunc.parent = originalFunc.parent
            bridgeFunc.annotations = originalFunc.annotations.filter {
                !it.isAnnotation(JsAnnotations.jsNameFqn) && !it.isAnnotation(JsAnnotations.jsStatic)
            }

            bridgeFunc.excludeFromJsExport(context)

            bridgeFunc.parameters.forEach {
                if (it.defaultValue != null) {
                    it.defaultValue = null
                    it.origin = EXPORTED_SUSPEND_FUNCTION_BRIDGE_PARAMETER_WITH_DEFAULT
                }
            }
        }

    private fun generatePromisifiedWrapper(
        originalFunc: IrSimpleFunction,
        isFakeOverride: Boolean = false,
        overriddenSymbols: List<IrSimpleFunctionSymbol> = emptyList(),
    ): IrSimpleFunction =
        context.irFactory.buildFun {
            updateFrom(originalFunc)
            name = Name.identifier("${originalFunc.name.asString()}${PROMISIFIED_WRAPPER_SUFFIX}")
            origin = if (originalFunc.isTopLevel || originalFunc.isStatic) originalFunc.origin else PROMISIFIED_MEMBER_WRAPPER
            isSuspend = false
            modality = Modality.OPEN
            startOffset = UNDEFINED_OFFSET
            endOffset = UNDEFINED_OFFSET
            if (isFakeOverride) this.isFakeOverride = true
        }.apply {
            parent = originalFunc.parent
            copyFunctionSignatureFrom(originalFunc, returnType = promiseClass.typeWith(originalFunc.returnType))
            parameters.forEach {
                if (it.defaultValue != null) {
                    it.origin = JsLoweredDeclarationOrigin.JS_SHADOWED_DEFAULT_PARAMETER
                    it.defaultValue = null
                }
            }

            this.overriddenSymbols = overriddenSymbols

            val [exportAnnotations, irrelevantAnnotations] = originalFunc.annotations.partition {
                it.isAnnotation(JsAnnotations.jsExportFqn) ||
                        it.isAnnotation(JsAnnotations.jsExportDefaultFqn) ||
                        it.isAnnotation(JsAnnotations.jsStatic)
            }

            annotations = exportAnnotations.compactIfPossible()

            addJsName(originalFunc.getJsNameOrKotlinName().identifier)

            if (originalFunc.isTopLevel) {
                if (!exportAnnotations.hasAnnotation(JsStandardClassIds.Annotations.JsExport)
                    && !exportAnnotations.hasAnnotation(JsStandardClassIds.Annotations.JsExportDefault)
                ) {
                    addJsExport()
                }
            }

            originalFunc.annotations = irrelevantAnnotations.compactIfPossible()

            if (originalFunc.modality == Modality.ABSTRACT) {
                modality = Modality.ABSTRACT
            } else if (!isFakeOverride) {
                body = context.createIrBuilder(symbol).irBlockBody(this) {
                    val call = irCallWithParametersOf(originalFunc, this@apply)

                    if (!this@PrepareSuspendFunctionsForExportLowering.context.configuration.compileLambdasAsEs6ArrowFunctions) {
                        val selfSaver = call.dispatchReceiver?.let(::createTmpVariable)
                        call.dispatchReceiver = selfSaver?.let(::irGet)
                    }

                    val promisifiedSuspendLambda = context.irFactory.buildFun {
                        name = SpecialNames.NO_NAME_PROVIDED
                        visibility = DescriptorVisibilities.LOCAL
                        isSuspend = true
                        returnType = call.type
                    }.also {
                        it.parent = this@apply
                        it.body = irBlockBody(it) { +irReturn(call) }
                    }

                    +irReturn(
                        irCall(promisifyFunctionSymbol).apply {
                            arguments[0] = JsIrBuilder.buildFunctionExpression(
                                suspendFunctionClassSymbol.typeWith(call.type),
                                promisifiedSuspendLambda,
                            )
                        })
                }
            }
        }

    private fun IrBuilderWithScope.irCallWithParametersOf(functionToCall: IrSimpleFunction, parametersSource: IrSimpleFunction): IrCall =
        irCall(functionToCall.symbol).apply {
            parametersSource.parameters.forEachIndexed { index, irValueParameter ->
                arguments[index] = irGet(irValueParameter)
            }
            parametersSource.typeParameters.forEachIndexed { index, irTypeParameter ->
                typeArguments[index] = irTypeParameter.defaultType
            }
        }

    private fun IrMutableAnnotationContainer.addJsName(name: String) {
        annotations = annotations memoryOptimizedPlus JsIrBuilder.buildAnnotation(jsNameAnnotation.symbol).apply {
            arguments[0] = JsIrBuilder.buildString(context.irBuiltIns.stringType, name)
        }
    }

    private fun IrMutableAnnotationContainer.addJsExport() {
        annotations = annotations memoryOptimizedPlus JsIrBuilder.buildAnnotation(jsExportAnnotation.symbol)
    }
}

@PhasePrerequisites(PrepareSuspendFunctionsForExportLowering::class)
class ReplaceExportedSuspendFunctionsCallsWithTheirBridgeCall(private val context: JsIrBackendContext) : BodyLoweringPass {
    override fun lower(irBody: IrBody, container: IrDeclaration) {
        // No need to replace calls inside synthetic $promisified and $suspendBridge function bodies
        if (container is IrSimpleFunction && container.isSyntheticSuspendCallContainer)
            return

        irBody.transformChildrenVoid(object : IrElementTransformerVoid() {
            override fun visitSimpleFunction(declaration: IrSimpleFunction): IrStatement {
                // In case of anonymous classes, we also need to exempt from replacing nested promisified and bridge function declarations
                if (declaration.isSyntheticSuspendCallContainer)
                    return declaration

                return super.visitSimpleFunction(declaration)
            }

            override fun visitCall(expression: IrCall): IrExpression {
                // In the case of super.suspendCall, as an optimization, we can keep the call without bridging it
                // since at compile time we know that it's always a Kotlin suspend function
                if (expression.superQualifierSymbol == null && expression.symbol.owner.isExportedSuspendFunction(context)) {
                    expression.symbol.owner
                        .let { it.virtualBridgeFunction ?: it.bridgeFunction }
                        ?.let { bridge -> expression.symbol = bridge.symbol }
                }

                return super.visitCall(expression)
            }
        })
    }

    private val IrSimpleFunction.isSyntheticSuspendCallContainer: Boolean
        get() = origin == EXPORTED_SUSPEND_FUNCTION_BRIDGE || origin == PROMISIFIED_MEMBER_WRAPPER
}

/** We need to ignore exporting of the original functions only after all the exported suspend function calls
 * were replaced with their bridge calls.
 *
 * If we do this to early (during the first lowering, as an example) the [isExportedSuspendFunction] will always return `false`
 **/
@PhasePrerequisites(PrepareSuspendFunctionsForExportLowering::class, ReplaceExportedSuspendFunctionsCallsWithTheirBridgeCall::class)
class IgnoreOriginalSuspendFunctionsThatWereExportedLowering(private val context: JsIrBackendContext) : DeclarationTransformer {
    override fun transformFlat(declaration: IrDeclaration): List<IrDeclaration>? {
        if (declaration is IrSimpleFunction && declaration.isExportedSuspendFunction(context)) {
            declaration.annotations = declaration.annotations.filter { !it.isAnnotation(JsAnnotations.jsNameFqn) }
            declaration.excludeFromJsExport(context)
        }

        return null
    }
}

private fun IrSimpleFunction.isExportedSuspendFunction(context: JsIrBackendContext): Boolean =
    isSuspend && isExported(context)

val IrValueParameter.isProxyParameterWithDefaultForExportedSuspendFunction: Boolean
    get() = origin == PrepareSuspendFunctionsForExportLowering.EXPORTED_SUSPEND_FUNCTION_BRIDGE_PARAMETER_WITH_DEFAULT

val IrOverridableDeclaration<*>.isPromisifiedMemberWrapper: Boolean
    get() = origin == PrepareSuspendFunctionsForExportLowering.PROMISIFIED_MEMBER_WRAPPER
