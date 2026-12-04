/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.backend.js.transformers.irToJs

import org.jetbrains.kotlin.backend.common.ErrorReportingContext
import org.jetbrains.kotlin.backend.common.compilationException
import org.jetbrains.kotlin.backend.common.getCompilerMessageLocation
import org.jetbrains.kotlin.backend.common.lower.AbstractSuspendFunctionsLowering
import org.jetbrains.kotlin.backend.common.lower.BOUND_VALUE_PARAMETER
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrFileEntry
import org.jetbrains.kotlin.ir.UNDEFINED_OFFSET
import org.jetbrains.kotlin.ir.backend.js.*
import org.jetbrains.kotlin.ir.backend.js.checkers.JsKlibErrors
import org.jetbrains.kotlin.ir.backend.js.ir.isBridge
import org.jetbrains.kotlin.ir.backend.js.lower.*
import org.jetbrains.kotlin.ir.backend.js.lower.coroutines.isProxyParameterWithDefaultForExportedSuspendFunction
import org.jetbrains.kotlin.ir.backend.js.lower.coroutines.shouldBeCompiledAsGenerator
import org.jetbrains.kotlin.ir.backend.js.utils.*
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.symbols.IrFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrSymbol
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.js.backend.ast.*
import org.jetbrains.kotlin.js.backend.ast.metadata.SideEffectKind
import org.jetbrains.kotlin.js.backend.ast.metadata.isGeneratorFunction
import org.jetbrains.kotlin.js.backend.ast.metadata.sideEffects
import org.jetbrains.kotlin.js.common.isValidES5Identifier
import org.jetbrains.kotlin.js.config.SourceMapNamesPolicy
import org.jetbrains.kotlin.js.config.SourceMapSourceEmbedding
import org.jetbrains.kotlin.js.config.compileLambdasAsEs6ArrowFunctions
import org.jetbrains.kotlin.js.config.useEs6ConstLet
import org.jetbrains.kotlin.js.parser.sourcemaps.*
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.JsStandardClassIds
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.util.OperatorNameConventions
import org.jetbrains.kotlin.utils.addToStdlib.runIf
import org.jetbrains.kotlin.utils.addToStdlib.safeAs
import org.jetbrains.kotlin.utils.memoryOptimizedMap
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

fun String.toWellKnownSymbolAccess(): JsExpression =
    jsElementAccess(this, JsNameRef("Symbol"))

fun jsUndefined(context: JsStaticContext): JsExpression {
    return when (val void = context.backendContext.getVoid()) {
        is IrGetField -> context.getNameForField(void.symbol.owner).makeRef()
        else -> JsNullLiteral()
    }
}

fun <T : JsNode> IrWhen.toJsNode(
    tr: BaseIrElementToJsNodeTransformer<T, JsGenerationContext>,
    context: JsGenerationContext,
    node: (JsExpression, T, T?) -> T,
    implicitElse: T? = null,
): T? =
    branches.foldRight(implicitElse) { br, n ->
        val body = br.result.accept(tr, context)
        if (isElseBranch(br)) body
        else {
            val condition = br.condition.accept(IrElementToJsExpressionTransformer(), context)
            node(condition, body, n).withSource(br, context)
        }
    }

fun jsElementAccess(name: String, receiver: JsExpression?): JsAssignableExpression =
    jsElementAccess(JsName(name, false), receiver)

fun jsElementAccess(name: JsName, computedName: JsExpression?, receiver: JsExpression?): JsAssignableExpression =
    computedName?.let { JsArrayAccess(receiver, it) }
        ?: jsElementAccess(name, receiver)

fun jsElementAccess(name: JsName, receiver: JsExpression?): JsAssignableExpression =
    if (receiver == null || name.ident.isValidES5Identifier()) {
        JsNameRef(name, receiver)
    } else {
        JsArrayAccess(receiver, JsStringLiteral(name.ident))
    }

fun jsAssignment(left: JsAssignableExpression, right: JsExpression) = JsAssignmentOperation.Simple(left, right)

fun prototypeOf(classNameRef: JsExpression, context: JsStaticContext) =
    JsInvocation(
        context
            .getNameForStaticFunction(context.backendContext.symbols.jsPrototypeOfSymbol.owner)
            .makeRef(),
        classNameRef
    )

fun objectCreate(prototype: JsExpression, context: JsStaticContext) =
    JsInvocation(
        context
            .getNameForStaticFunction(context.backendContext.symbols.jsObjectCreateSymbol.owner)
            .makeRef(),
        prototype
    )

fun defineProperty(
    obj: JsExpression,
    name: String,
    getter: JsExpression?,
    setter: JsExpression?,
    context: JsStaticContext,
    enumerable: Boolean = false,
): JsExpression {
    return JsInvocation(
        context
            .getNameForStaticFunction(context.backendContext.symbols.jsDefinePropertySymbol.owner)
            .makeRef(),
        listOfNotNull(
            obj,
            JsStringLiteral(name),
            getter ?: runIf(setter != null) { jsUndefined(context) },
            setter ?: runIf(enumerable) { jsUndefined(context) },
            runIf(enumerable) { JsBooleanLiteral(enumerable) }
        )
    )
}

private var IrFunction.cachedOutlinedJsCode: JsFunction? by irAttribute(copyByDefault = false)

context(context: JsIrBackendContext)
fun IrFunction.getJsCode(): JsFunction? {
    cachedOutlinedJsCode?.let {
        return it
    }

    parseJsFromAnnotation(
        declaration = this,
        annotationClassId = JsStandardClassIds.Annotations.JsOutlinedFunction,
        annotationParam = "jsFunctionExpression",
        convertVarsToLets = context.configuration.useEs6ConstLet,
    )?.let { [annotation, parsedJsFunction] ->
        val sourceMap = annotation.getConstArgument<String>("sourceMap")
        val parsedSourceMap = sourceMap?.let { parseSourceMap(it, fileOrNull, annotation) }
        if (parsedSourceMap != null) {
            val remapper = SourceMapLocationRemapper(parsedSourceMap)
            remapper.remap(parsedJsFunction)
        }
        cachedOutlinedJsCode = parsedJsFunction
        return parsedJsFunction
    }

    parseJsFromAnnotation(
        declaration = this,
        annotationClassId = JsStandardClassIds.Annotations.JsFun,
        annotationParam = "code",
        convertVarsToLets = context.configuration.useEs6ConstLet,
    )?.let { [_, parsedJsFunction] ->
        cachedOutlinedJsCode = parsedJsFunction
        return parsedJsFunction
    }

    return null
}

private fun parseJsFromAnnotation(
    declaration: IrDeclaration,
    annotationClassId: ClassId,
    annotationParam: String,
    convertVarsToLets: Boolean,
): Pair<IrAnnotation, JsFunction>? {
    val annotation = declaration.getAnnotation(annotationClassId.asSingleFqName())
        ?: return null
    val jsCode = annotation.argumentMapping[Name.identifier(annotationParam)]
        ?: compilationException("@${annotationClassId.shortClassName} annotation must contain the JS code argument", annotation)
    val statements = translateJsCodeIntoStatementList(jsCode, declaration, convertVarsToLets)
        ?: compilationException("Could not parse JS code", annotation)
    val parsedJsFunction = statements.singleOrNull()
        ?.safeAs<JsExpressionStatement>()
        ?.expression
        ?.safeAs<JsFunction>()
        ?: compilationException("Provided JS code is not a js function", annotation)
    return annotation to parsedJsFunction
}

context(reportingContext: ErrorReportingContext)
private fun parseSourceMap(sourceMap: String, file: IrFile?, annotation: IrAnnotation): SourceMap? {
    if (sourceMap.isEmpty()) return null
    return when (val result = SourceMapParser.parse(sourceMap)) {
        is SourceMapSuccess -> result.value
        is SourceMapError -> {
            reportingContext.diagnosticReporter.report(
                JsKlibErrors.JS_SOURCE_MAP_WARNING,
                """
                        Invalid source map in annotation:
                        ${annotation.dumpKotlinLike()}
                        ${result.message.replaceFirstChar(Char::uppercase)}.
                        Some debug information may be unavailable.
                        If you believe this is not your fault, please create an issue: https://kotl.in/issue
                        """.trimIndent(),
                file?.getCompilerMessageLocation(annotation)
            )
            null
        }
    }
}

fun translateFunction(
    declaration: IrFunction,
    name: JsName?,
    computedName: JsExpression?,
    context: JsGenerationContext
): JsFunction {
    with(context.staticContext.backendContext) {
        declaration.getJsCode()?.let { function ->
            function.name = name
            function.computedName = computedName
            return function
        }
    }

    val localNameGenerator = context.localNames
        ?: LocalNameGenerator(context.staticContext.globalNameScope).also {
            declaration.acceptChildrenVoid(it)
            declaration.parentClassOrNull?.thisReceiver?.acceptVoid(it)
        }

    val functionContext = context.newDeclaration(
        declaration,
        localNameGenerator,
        declaration.sourceFileWhenInlined ?: context.currentFileEntry
    )

    val body = declaration.body?.accept(IrElementToJsStatementTransformer(), functionContext) as? JsBlock ?: JsBlock()

    val function = JsFunction(emptyScope, body, "member function ${name ?: "annon"}")
        .apply {
            if (declaration.isEs6ConstructorReplacement) modifiers.add(JsFunction.Modifier.STATIC)
            if (declaration.shouldBeCompiledAsGenerator) {
                name?.isGeneratorFunction = true
                computedName?.isGeneratorFunction = true
                modifiers.add(JsFunction.Modifier.GENERATOR)
            }
        }
        .withSource(declaration, context, useNameOf = declaration)

    function.name = name
    function.computedName = computedName

    declaration.nonDispatchParameters.forEach { param ->
        val name = functionContext.getNameForValueDeclaration(param)
        val defaultValue = param.defaultValue?.expression
        val jsDefaultValue = defaultValue?.accept(IrElementToJsExpressionTransformer(), functionContext)
        function.parameters.add(JsParameter(JsDeclarable.Named(name), jsDefaultValue).withSource(param, functionContext, useNameOf = param))
    }

    check(!declaration.isSuspend) { "All Suspend functions should be lowered" }

    declaration.effects?.compute()?.let {
        function.sideEffects = it.toJs()
    }

    return function
}

fun EffectsKind.toJs(): SideEffectKind = when (this) {
    EffectsKind.PURE -> SideEffectKind.PURE
    EffectsKind.READ -> SideEffectKind.DEPENDS_ON_STATE
    EffectsKind.WRITE -> SideEffectKind.AFFECTS_STATE
}

private fun isFunctionTypeInvoke(receiver: JsExpression?, call: IrCall): Boolean {
    if (receiver == null || receiver is JsThisRef) return false
    val simpleFunction = call.symbol.owner
    val receiverType = simpleFunction.dispatchReceiverParameter?.type ?: return false

    if (call.origin === JsStatementOrigins.EXPLICIT_INVOKE) return false

    val isInvokeFun = simpleFunction.name == OperatorNameConventions.INVOKE
    if (!isInvokeFun) return false

    val isNonSuspendFunction = receiverType.isFunctionTypeOrSubtype() && !receiverType.isSuspendFunctionTypeOrSubtype()
    val isSuspendFunction = receiverType.isSuspendFunction()

    // Dce can eliminate Function parent of SuspendFunctionN
    // So we need to check them separately
    return isNonSuspendFunction || isSuspendFunction
}

fun translateCall(
    expression: IrCall,
    context: JsGenerationContext,
    transformer: IrElementToJsExpressionTransformer,
): JsExpression {
    val function = expression.symbol.owner.realOverrideTarget
    val currentFunction = context.currentFunction
    val currentDispatchReceiver = currentFunction?.parentClassOrNull
    val staticContext = context.staticContext

    staticContext.intrinsics[function.symbol]?.let {
        return it(expression, context)
    }

    val jsDispatchReceiver = expression.dispatchReceiver?.accept(transformer, context)
    val nonDispatchArguments = translateNonDispatchCallArguments(expression, context, transformer)

    // Transform external and interface's property accessor call
    // @JsName-annotated and @JsSymbol-annotated external and interface's property accessors are translated as function calls
    if (function.getJsName() == null && function.getJsSymbol() == null) {
        val property = function.correspondingPropertySymbol?.owner
        if (
            property != null && !currentFunction.isBridge() &&
            (property.isEffectivelyExternal() ||
                    function.isExportedMember(staticContext.backendContext) && expression.superQualifierSymbol == null)
        ) {
            if (function.overriddenSymbols.isEmpty() || function.overriddenStableProperty(staticContext.backendContext)) {
                val propertyName = context.getNameForProperty(property)

                val nameRef = when (jsDispatchReceiver) {
                    null -> JsNameRef(propertyName)
                    else -> jsElementAccess(propertyName.ident, jsDispatchReceiver)
                }
                return when (function) {
                    property.getter -> nameRef
                    property.setter -> jsAssignment(nameRef, nonDispatchArguments.single().jsArgument)
                    else -> compilationException(
                        "Function must be an accessor of corresponding property",
                        function
                    )
                }
            }
        }
    }

    if (isFunctionTypeInvoke(jsDispatchReceiver, expression) || expression.symbol.owner.isJsNativeInvoke()) {
        val invokeOn = jsDispatchReceiver ?: nonDispatchArguments.single { it.parameter.kind == IrParameterKind.ExtensionReceiver }.jsArgument
        return JsInvocation(invokeOn, nonDispatchArguments.map { it.jsArgument } - invokeOn)
    }

    expression.superQualifierSymbol?.let { superQualifier ->
        val [target: IrSimpleFunction, klass: IrClass] = if (superQualifier.owner.isInterface) {
            val impl = function.resolveFakeOverrideOrFail()
            Pair(impl, impl.parentAsClass)
        } else {
            Pair(function, superQualifier.owner)
        }

        val symbolKey = target.getJsSymbolForOverriddenDeclaration()?.toWellKnownSymbolAccess()
        val targetName = context.getNameForMemberFunction(target)

        if (currentDispatchReceiver.canUseSuperRef(context, klass)) {
            return JsInvocation(
                jsElementAccess(targetName, symbolKey, JsSuperRef()),
                nonDispatchArguments.map { it.jsArgument })
        }

        val callRef = if (klass.isInterface) {
            val nameForStaticDeclaration = context.getNameForStaticDeclaration(target)
            JsNameRef(Namer.CALL_FUNCTION, JsNameRef(nameForStaticDeclaration))
        } else {
            val qualifierName = klass.getClassRef(staticContext)
            val targetName = context.getNameForMemberFunction(target)
            val qPrototype = jsElementAccess(targetName, symbolKey, prototypeOf(qualifierName, staticContext))
            JsNameRef(Namer.CALL_FUNCTION, qPrototype)
        }

        return JsInvocation(callRef, listOfNotNull(jsDispatchReceiver) + nonDispatchArguments.map { it.jsArgument })
    }

    val isExternalVararg = function.isEffectivelyExternal() && function.parameters.any { it.isVararg }

    val symbolKey = function.getJsSymbolForOverriddenDeclaration()?.toWellKnownSymbolAccess()
    val functionName = when (jsDispatchReceiver) {
        null -> context.getNameForStaticFunction(function)
        else -> context.getNameForMemberFunction(function)
    }

    val ref = when (jsDispatchReceiver) {
        null -> JsNameRef(functionName)
        else -> jsElementAccess(functionName, symbolKey, jsDispatchReceiver)
    }

    if (functionName.isGeneratorFunction || symbolKey?.isGeneratorFunction == true) {
        (ref.commentsBeforeNode ?: mutableListOf<JsComment>().also { ref.commentsBeforeNode = it })
            .add(JsMultiLineComment("#__NOINLINE__"))
    }

    return if (isExternalVararg) {
        val argumentsAsSingleArray = argumentsWithVarargAsSingleArray(nonDispatchArguments, context)
        if (jsDispatchReceiver != null) {
            if (argumentsAsSingleArray is JsArrayLiteral) {
                JsInvocation(
                    jsElementAccess(functionName, symbolKey, jsDispatchReceiver),
                    argumentsAsSingleArray.expressions
                )
            } else {
                // TODO: Do not create IIFE at all? (Currently there is no reliable way to create temporary variable in current scope)
                val receiverName = JsName("\$externalVarargReceiverTmp", false)
                val receiverRef = receiverName.makeRef()

                val iifeFun = JsFunction(
                    emptyScope,
                    JsBlock(
                        JsVars(context.varVariant(isMutable = false), JsVars.JsVar(receiverName, jsDispatchReceiver)),
                        JsReturn(
                            JsInvocation(
                                JsNameRef("apply", jsElementAccess(functionName.ident, receiverRef)),
                                listOf(
                                    receiverRef,
                                    argumentsAsSingleArray
                                )
                            )
                        )
                    ),
                    "VarargIIFE"
                )

                JsInvocation(
                    // Create scope for temporary variable holding dispatch receiver
                    // It is used both during method reference and passing `this` value to `apply` function.
                    JsNameRef(
                        "call",
                        iifeFun
                    ),
                    JsThisRef()
                )
            }
        } else {
            if (argumentsAsSingleArray is JsArrayLiteral) {
                JsInvocation(
                    JsNameRef(functionName),
                    argumentsAsSingleArray.expressions
                )
            } else {
                JsInvocation(
                    JsNameRef("apply", JsNameRef(functionName)),
                    listOf(JsNullLiteral(), argumentsAsSingleArray)
                )
            }
        }
    } else {
        JsInvocation(ref, nonDispatchArguments.map { it.jsArgument }).pureIfPossible(function, context)
    }
}

private fun JsInvocation.pureIfPossible(function: IrFunction, context: JsGenerationContext) = apply {
    if (function.symbol.isUnitInstanceFunction(context.staticContext.backendContext)) {
        sideEffects = SideEffectKind.PURE
        qualifier.sideEffects = SideEffectKind.PURE
    }
}

internal fun argumentsWithVarargAsSingleArray(
    arguments: List<TranslatedCallArgument>,
    context: JsGenerationContext,
): JsExpression {
    // External vararg arguments should be represented in JS as multiple "plain" arguments (opposed to arrays in Kotlin)
    // We are using `Function.prototype.apply` function to pass all arguments as a single array.
    // For this purpose are concatenating non-vararg arguments with vararg.
    var arraysForConcat = mutableListOf<JsExpression>()
    val concatElements = mutableListOf<JsExpression>()
    for ((parameter, irArgument, jsArgument) in arguments) {
        // Call `Array.prototype.slice` on vararg arguments in order to convert array-like objects into proper arrays
        if (parameter.isVararg) {
            if (arraysForConcat.isNotEmpty()) {
                concatElements.add(JsArrayLiteral(arraysForConcat))
            }
            arraysForConcat = mutableListOf()

            val varargArgument = when (jsArgument) {
                is JsArrayLiteral -> jsArgument
                is JsNew -> jsArgument.arguments.firstOrNull() as? JsArrayLiteral
                else -> null
            } ?: if (irArgument is IrCall && irArgument.symbol == context.staticContext.backendContext.symbols.arrayConcat)
                jsArgument
            else
                JsInvocation(JsNameRef("call", JsNameRef("slice", JsArrayLiteral())), jsArgument)

            concatElements.add(varargArgument)
        } else {
            arraysForConcat.add(jsArgument)
        }
    }

    if (arraysForConcat.isNotEmpty()) {
        concatElements.add(JsArrayLiteral(arraysForConcat))
    }

    if (concatElements.isEmpty()) {
        return JsArrayLiteral()
    }

    if (concatElements.all { it is JsArrayLiteral }) {
        return concatElements
            .fold(mutableListOf<JsExpression>()) { aggregatedArrayExpressions, arrayLiteral ->
                arrayLiteral as JsArrayLiteral
                aggregatedArrayExpressions.addAll(arrayLiteral.expressions)
                aggregatedArrayExpressions
            }
            .let { JsArrayLiteral(it) }
    }

    return when (concatElements.size) {
        1 -> concatElements[0]
        else -> JsInvocation(
            JsNameRef("concat", concatElements.first()),
            concatElements.drop(1)
        )
    }
}

internal data class TranslatedCallArgument(
    val parameter: IrValueParameter,
    val irArgument: IrExpression?,
    val jsArgument: JsExpression,
)

internal fun translateNonDispatchCallArguments(
    expression: IrMemberAccessExpression<IrFunctionSymbol>,
    context: JsGenerationContext,
    transformer: IrElementToJsExpressionTransformer,
    allowDropTailVoids: Boolean = true,
): List<TranslatedCallArgument> {
    val function = expression.symbol.owner.realOverrideTarget
    check(!function.isSuspend) { "Suspend functions should be lowered" }
    val validWithNullArgs = expression.validWithNullArgs()

    return function.nonDispatchParameters
        .map { parameter ->
            val argument = expression.arguments[parameter.indexInParameters]
            if (argument == null && !(validWithNullArgs || parameter.isBoxParameter || parameter.isProxyParameterWithDefaultForExportedSuspendFunction)) {
                compilationException("Argument for parameter ${parameter.name} cannot be null", expression)
            }
            var jsArgument = when {
                allowDropTailVoids && (argument == null || argument.isVoidGetter(context)) -> null
                else -> argument?.accept(transformer, context)
            }

            val isEmptyExternalVararg = validWithNullArgs &&
                    parameter.isVararg &&
                    jsArgument is JsArrayLiteral &&
                    jsArgument.expressions.isEmpty()
            if (isEmptyExternalVararg && parameter.indexInParameters == function.parameters.lastIndex) {
                jsArgument = null
            }

            Triple(parameter, argument, jsArgument)
        }
        .dropLastWhile { [_, _, jsArgument] -> jsArgument == null }
        .memoryOptimizedMap { [irParameter, irArgument, jsArgument] ->
            TranslatedCallArgument(
                irParameter,
                irArgument,
                jsArgument ?: jsUndefined(context.staticContext),
            )
        }
}

private fun IrExpression.isVoidGetter(context: JsGenerationContext): Boolean = this is IrGetField &&
        symbol.owner.correspondingPropertySymbol == context.staticContext.backendContext.symbols.void


private fun IrMemberAccessExpression<*>.validWithNullArgs() =
    this is IrFunctionAccessExpression && symbol.owner.isExternalOrInheritedFromExternal()

fun JsStatement.asBlock() = this as? JsBlock ?: JsBlock(this)

// Partially copied from org.jetbrains.kotlin.js.translate.utils.JsAstUtils
object JsAstUtils {
    private fun deBlockIfPossible(statement: JsStatement): JsStatement {
        return if (statement is JsBlock && statement.statements.size == 1) {
            statement.statements[0]
        } else {
            statement
        }
    }

    fun newJsIf(
        ifExpression: JsExpression,
        thenStatement: JsStatement,
        elseStatement: JsStatement? = null,
    ): JsIf {
        return JsIf(ifExpression, deBlockIfPossible(thenStatement), elseStatement?.let { deBlockIfPossible(it) })
    }

    fun and(op1: JsExpression, op2: JsExpression): JsBinaryOperation {
        return JsBinaryOperation(JsBinaryOperator.AND, op1, op2)
    }

    fun or(op1: JsExpression, op2: JsExpression): JsBinaryOperation {
        return JsBinaryOperation(JsBinaryOperator.OR, op1, op2)
    }

    fun equality(arg1: JsExpression, arg2: JsExpression): JsBinaryOperation {
        return JsBinaryOperation(JsBinaryOperator.REF_EQ, arg1, arg2)
    }

    fun assignment(left: JsAssignableExpression, right: JsExpression): JsAssignmentOperation.Simple {
        return JsAssignmentOperation.Simple(left, right)
    }

    fun sum(left: JsExpression, right: JsExpression): JsBinaryOperation {
        return JsBinaryOperation(JsBinaryOperator.ADD, left, right)
    }

    fun div(left: JsExpression, right: JsExpression): JsBinaryOperation {
        return JsBinaryOperation(JsBinaryOperator.DIV, left, right)
    }

    fun mod(left: JsExpression, right: JsExpression): JsBinaryOperation {
        return JsBinaryOperation(JsBinaryOperator.MOD, left, right)
    }

    fun not(expression: JsExpression): JsPrefixOperation {
        return JsPrefixOperation(JsUnaryOperator.NOT, expression)
    }

    fun typeOfIs(expression: JsExpression, string: JsStringLiteral): JsBinaryOperation {
        return equality(JsPrefixOperation(JsUnaryOperator.TYPEOF, expression), string)
    }

    fun newVar(name: JsName, expr: JsExpression?): JsVars {
        return JsVars(JsVars.Variant.Var, JsVars.JsVar(name, expr))
    }
}

internal fun <T : JsNode> T.withSource(
    node: IrElement,
    context: JsGenerationContext,
    useNameOf: IrDeclarationWithName? = null,
    container: IrDeclaration? = null,
): T {
    addSourceInfoIfNeed(node, context, useNameOf, container)
    return this
}

@Suppress("NOTHING_TO_INLINE")
private inline fun <T : JsNode> T.addSourceInfoIfNeed(
    node: IrElement,
    context: JsGenerationContext,
    useNameOf: IrDeclarationWithName?,
    container: IrDeclaration?,
) {
    val sourceMapsInfo = context.staticContext.backendContext.sourceMapsInfo ?: return
    val originalName = useNameOf?.originalNameForUseInSourceMap(sourceMapsInfo.namesPolicy)
    val location = context.getStartLocationForIrElement(node, originalName) ?: return
    val isNodeFromCurrentModule = context.currentInlineFunction?.fileOrNull?.module?.let { moduleOfCurrentFunction ->
        moduleOfCurrentFunction == context.staticContext.backendContext.irModule
    } ?: true

    // TODO maybe it's better to fix in JsExpressionStatement
    val locationTarget = if (this is JsExpressionStatement) this.expression else this

    if (locationTarget is JsBlock && (node is IrBlockBody || node is IrBlock)) {
        locationTarget.closingBraceSource = if (container is IrConstructor) {
            // This is a hack. Without this special case, the closing brace in the generated code for constructors would always be mapped
            // to the closing brace of the Kotlin class declaration.
            context.getStartLocationForIrElement(node)
        } else {
            context.getEndLocationForIrElement(node)?.run {
                // Assuming that endOffset for IrBlock and IrBlockBody points to the character after the closing brace.
                // TODO: This doesn't produce good results if the node originates from an expression body
                // (meaning, in the source code; not to be confused with IrExpressionBody)
                if (startChar > 0) copy(startChar = startChar - 1) else null
            }
        }
    }

    locationTarget.source = when (sourceMapsInfo.sourceMapContentEmbedding) {
        SourceMapSourceEmbedding.NEVER -> location
        SourceMapSourceEmbedding.INLINING -> if (isNodeFromCurrentModule) location else location.withEmbeddedSource(context)
        SourceMapSourceEmbedding.ALWAYS -> location.withEmbeddedSource(context)
    }
}

private fun JsLocation.withEmbeddedSource(
    @Suppress("UNUSED_PARAMETER")
    context: JsGenerationContext,
): JsLocationWithEmbeddedSource {
    // FIXME: fileIdentity is used to distinguish between different files with the same paths.
    // For now we use the file's path to read its content, which makes fileIdentity useless.
    // However, when we have a mechanism to reliably get the source code from an IrFile or IrFileEntry no matter what's stored
    // in fileEntry.name (including the source code for external libraries or klibs with relative paths in them).
    // Another issue is that JS AST serializer/deserializer ignores fileIdentity, which means that this will not work with incremental
    // compilation.
    return JsLocationWithEmbeddedSource(this, fileIdentity = null /*context.currentFile.fileEntry*/) {
        try {
            InputStreamReader(FileInputStream(file), StandardCharsets.UTF_8)
        } catch (_: IOException) {
            // TODO: If the source file is not available at path (e. g. it's an stdlib file), use heuristics to find it.
            // If all heuristics fail, use dumpKotlinLike() on freshly deserialized IrFile.
            null
        }
    }
}

fun IrElement.getStartSourceLocation(container: IrDeclaration): JsLocation? {
    val fileEntry = container.getSourceFile() ?: return null
    return getStartSourceLocation(fileEntry)
}

fun IrElement.getStartSourceLocation(fileEntry: IrFileEntry) =
    getSourceLocation(fileEntry) { startOffset }

inline fun IrElement.getSourceLocation(fileEntry: IrFileEntry, offsetSelector: IrElement.() -> Int): JsLocation? {
    if (this is IrDeclaration && this.symbol.shouldIgnore)
        return JsLocation.IGNORED
    if (startOffset == UNDEFINED_OFFSET || endOffset == UNDEFINED_OFFSET) return null
    val path = fileEntry.name
    val offset = offsetSelector()
    (val startLine = line, val startColumn = column) = fileEntry.getLineAndColumnNumbers(offset)
    return runIf(startLine >= 0 && startColumn >= 0) {
        JsLocation(path, startLine, startColumn)
    }
}

/**
 * Returns a name of the original Kotlin declaration, or null, if it is a compiler generated declaration.
 */
private fun IrDeclarationWithName.originalNameForUseInSourceMap(policy: SourceMapNamesPolicy): String? {
    if (policy == SourceMapNamesPolicy.NO) return null
    when (this) {
        is IrField -> correspondingPropertySymbol?.let {
            return it.owner.originalNameForUseInSourceMap(policy)
        }

        is IrFunction -> {
            this.originalFqName?.let {
                return if (policy == SourceMapNamesPolicy.FULLY_QUALIFIED_NAMES) {
                    it.asString()
                } else {
                    it.shortNameOrSpecial().asString()
                }
            }
            if (policy == SourceMapNamesPolicy.FULLY_QUALIFIED_NAMES) {
                fqNameWhenAvailable?.let {
                    return it.asString()
                }
            }
        }

        is IrValueDeclaration -> if (origin !in nameMappingOriginAllowList) {
            return null
        }
    }
    return name.asString()
}

private val nameMappingOriginAllowList = setOf(
    IrDeclarationOrigin.DEFINED,
    IrDeclarationOrigin.FOR_LOOP_VARIABLE,
    IrDeclarationOrigin.CATCH_PARAMETER,
    IrDeclarationOrigin.CONTINUATION,
    BOUND_VALUE_PARAMETER,
    JsLoweredDeclarationOrigin.JS_SHADOWED_DEFAULT_PARAMETER,
)

private fun IrClass?.canUseSuperRef(context: JsGenerationContext, superClass: IrClass): Boolean {
    val currentFunction = context.currentFunction ?: return false

    if (this == null || !context.staticContext.backendContext.es6mode || superClass.isInterface || isInner || isOriginallyLocal) return false

    // Account for lambda expressions as well.
    val currentFunctionsIncludingParents = currentFunction.parentDeclarationsWithSelf.filterIsInstance<IrFunction>().toList()

    if (currentFunctionsIncludingParents.size > 1 && !context.staticContext.backendContext.configuration.compileLambdasAsEs6ArrowFunctions) {
        // super is not allowed inside anonymous functions that are not arrows.
        return false
    }

    fun IrFunction.isCoroutine(): Boolean =
        parentClassOrNull?.superClass?.symbol == context.staticContext.backendContext.symbols.coroutineImpl

    return currentFunctionsIncludingParents.none { it.isEs6ConstructorReplacement || it.shouldBeCompiledAsGenerator || it.isCoroutine() }
}

private val debugFriendlyOrigins: Set<IrDeclarationOrigin> = hashSetOf(
    IrDeclarationOrigin.DEFINED,
    IrDeclarationOrigin.LOCAL_FUNCTION,
    IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA,
    IrDeclarationOrigin.FUNCTION_FOR_DEFAULT_PARAMETER,
    IrDeclarationOrigin.LOWERED_SUSPEND_FUNCTION,
    AbstractSuspendFunctionsLowering.DECLARATION_ORIGIN_COROUTINE_IMPL_INVOKE,
    ENUM_ENTRIES_INITIALIZER_ORIGIN,
    SecondaryConstructorLowering.SECONDARY_CONSTRUCTOR_INIT_ORIGIN,
    WebStaticInitializersDeclarationLowering.STATIC_CLASS_INITIALIZER,
    WebCallableReferenceLowering.LIFTED_CALLABLE_REFERENCE_FUNCTION,
    ES6_PRIMARY_CONSTRUCTOR_REPLACEMENT,
    ES6_CONSTRUCTOR_REPLACEMENT,
)

val IrDeclaration.isInlinedCode: Boolean
    get() = this is IrFunction && (isInline || origin == IrDeclarationOrigin.INLINE_LAMBDA)

val IrDeclaration.isStdlibDeclaration: Boolean
    get() = getPackageFragment().packageFqName.startsWith(StandardClassIds.BASE_KOTLIN_PACKAGE)

val IrDeclaration.isArtificialDeclarationOfLambdaImpl: Boolean
    get() = parentClassOrNull?.origin == WebCallableReferenceLowering.LAMBDA_IMPL &&
            origin != IrDeclarationOrigin.DEFINED &&
            origin != WebCallableReferenceLowering.LIFTED_CALLABLE_REFERENCE_FUNCTION &&
            origin != AbstractSuspendFunctionsLowering.DECLARATION_ORIGIN_COROUTINE_IMPL_INVOKE

val IrSymbol?.shouldIgnore: Boolean
    get() {
        val owner = this?.owner as? IrDeclaration ?: return false
        return owner.isStdlibDeclaration || owner.isArtificialDeclarationOfLambdaImpl || owner.origin !in debugFriendlyOrigins
    }

internal fun JsIrBackendContext.varVariant(isMutable: Boolean): JsVars.Variant = when {
    !configuration.useEs6ConstLet -> JsVars.Variant.Var
    isMutable -> JsVars.Variant.Let
    else -> JsVars.Variant.Const
}

internal fun JsStaticContext.varVariant(isMutable: Boolean): JsVars.Variant =
    backendContext.varVariant(isMutable)

internal fun JsGenerationContext.varVariant(isMutable: Boolean): JsVars.Variant =
    staticContext.varVariant(isMutable)
