/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.common.lower

import org.jetbrains.kotlin.backend.common.*
import org.jetbrains.kotlin.backend.common.descriptors.synthesizedString
import org.jetbrains.kotlin.backend.common.lower.ClosureAnnotator.ClosureBuilder
import org.jetbrains.kotlin.backend.common.phaser.PhasePrerequisites
import org.jetbrains.kotlin.config.AnalysisFlags
import org.jetbrains.kotlin.config.languageVersionSettings
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.DescriptorVisibility
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.*
import org.jetbrains.kotlin.ir.builders.declarations.buildConstructor
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.builders.declarations.buildValueParameter
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.*
import org.jetbrains.kotlin.ir.symbols.IrFieldSymbol
import org.jetbrains.kotlin.ir.symbols.IrValueParameterSymbol
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.symbols.impl.IrFieldSymbolImpl
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.defaultType
import org.jetbrains.kotlin.ir.types.impl.IrSimpleTypeImpl
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrTypeTransformer
import org.jetbrains.kotlin.ir.visitors.IrVisitor
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.utils.addToStdlib.assignFrom
import org.jetbrains.kotlin.utils.memoryOptimizedMap

interface VisibilityPolicy {
    fun forClass(declaration: IrClass, inPublicInlineScope: Boolean): DescriptorVisibility = DescriptorVisibilities.PRIVATE
    fun forConstructor(declaration: IrConstructor, inInlineFunctionScope: Boolean): DescriptorVisibility = DescriptorVisibilities.PRIVATE
    fun forCapturedField(value: IrValueSymbol): DescriptorVisibility = DescriptorVisibilities.PRIVATE
    fun forSimpleFunction(declaration: IrSimpleFunction): DescriptorVisibility = DescriptorVisibilities.PRIVATE

    companion object {
        val DEFAULT = object : VisibilityPolicy {}
    }
}

val BOUND_VALUE_PARAMETER by IrDeclarationOriginImpl.Synthetic

val BOUND_RECEIVER_PARAMETER by IrDeclarationOriginImpl.Synthetic


/**
 * Prepares local declarations like classes and functions for being lifted into the nearest declaration container, adding explicit
 * type and value parameters if the local declaration captures a type parameter or a value from the outer scope.
 *
 * (Note: in the JVM backend, we don't remap captured type parameters inside local declarations for reasons described
 * in [this commit](https://github.com/JetBrains/kotlin/commit/9ce6fd9a15618b856b64efd449799f2b5c379eb5).)
 *
 * Lifting is done in a separate lowering [LocalDeclarationPopupLowering].
 *
 * For example, transforms this
 * ```kotlin
 * fun <T> foo(t: T, i: Int) {
 *   class Local<S> {
 *     private val t: T
 *     private val s: S
 *     constructor(t: T, s: S) {
 *       this.t = t
 *       this.s = s
 *     }
 *     fun getI(): Int {
 *       return i
 *     }
 *   }
 *
 *   fun bar<S>(s: S): String {
 *     return s.toString() + t.toString() + i.toString()
 *   }
 *
 *   println(Local<String>(t, "hello").getI())
 *   println(bar<String>("hello"))
 * }
 * ```
 * into this:
 * ```kotlin
 * fun <T> foo(t: T, i: Int) {
 *   class Local<S, T1> {
 *     private val t: T1
 *     private val s: S
 *     private /*field*/ val i$0: Int
 *     constructor(t: T1, s: S, i$0: Int) {
 *       this.t = t
 *       this.s = s
 *       this.i$0 = i$0
 *     }
 *     fun getI(): Int {
 *       return this.i$0
 *     }
 *   }
 *   println(Local<String, T>(t, "hello", i).getI())
 *   println(bar<T, String>("hello"))
 * }
 *
 * fun bar<T1, S>(s: S, t$0: T1, i$0: Int): String {
 *   return s.toString() + t$0.toString() + i$0.toString()
 * }
 * ```
 */
@PhasePrerequisites(SharedVariablesLowering::class, LocalDelegatedPropertiesLowering::class)
open class LocalDeclarationsLowering(
    open val context: LoweringContext,
    val visibilityPolicy: VisibilityPolicy = VisibilityPolicy.DEFAULT,
    val forceFieldsForInlineCaptures: Boolean = false, // See `LocalClassContext`
    val remapCapturedTypesInExtractedLocalDeclarations: Boolean = true,
    val closureBuilders: MutableMap<IrDeclaration, ClosureBuilder> = mutableMapOf(),
    val transformedDeclarations: MutableMap<IrSymbolOwner, IrDeclaration> = mutableMapOf(),
    val newParameterToCaptured: MutableMap<IrValueParameter, IrValueSymbol> = mutableMapOf(),
    val newParameterToOld: MutableMap<IrValueParameter, IrValueParameter> = mutableMapOf(),
    val oldParameterToNew: MutableMap<IrValueParameter, IrValueParameter> = mutableMapOf(),
    val considerRichFunctionReferenceInvokeFunctionsAsLocal: Boolean = false,
) : BodyLoweringPass {

    override fun lower(irFile: IrFile) {
        runOnFilePostfix(irFile)
    }

    /**
     * An experiment: with the system property `kotlin.ir.lowering.localDeclarations.skipBodies` set to `true`, a body without
     * local declarations is left alone even if a declaration of another body was transformed before.
     */
    private val skipsBodiesWithoutLocalDeclarations: Boolean =
        System.getProperty("kotlin.ir.lowering.localDeclarations.skipBodies") == "true"

    companion object {
        val DECLARATION_ORIGIN_FIELD_FOR_CAPTURED_VALUE =
            IrDeclarationOriginImpl("FIELD_FOR_CAPTURED_VALUE", isSynthetic = true)

        val DECLARATION_ORIGIN_FIELD_FOR_CROSSINLINE_CAPTURED_VALUE =
            IrDeclarationOriginImpl("FIELD_FOR_CROSSINLINE_CAPTURED_VALUE", isSynthetic = true)
    }

    override fun lower(irBody: IrBody, container: IrDeclaration) {
        LocalDeclarationsTransformer(
            irElement = irBody,
            container = container,
            transformedDeclarations = transformedDeclarations,
            newParameterToCaptured = newParameterToCaptured,
            newParameterToOld = newParameterToOld,
            oldParameterToNew = oldParameterToNew
        ).lowerLocalDeclarations()
    }

    fun lower(irBlock: IrBlock, container: IrDeclaration, closestParent: IrDeclarationParent) {
        LocalDeclarationsTransformer(
            irElement = irBlock,
            container = container,
            transformedDeclarations = transformedDeclarations,
            newParameterToCaptured = newParameterToCaptured,
            newParameterToOld = newParameterToOld,
            oldParameterToNew = oldParameterToNew,
            closestParent = closestParent,
            dontCaptureOutsideOfContainer = true
        ).lowerLocalDeclarations()
    }

    /**
     * The name that the local function [declaration] gets when it is lifted.
     */
    fun nameOfLiftedFunction(declaration: IrSimpleFunction): Name = declaration.inventedNameForLocalFunction ?: declaration.name

    open fun getReplacementSymbolForCaptured(container: IrDeclaration, symbol: IrValueSymbol): IrValueSymbol = symbol

    open fun processLocalClass(declaration: IrClass, inPublicInlineScope: Boolean) {}

    /**
     * The name that a captured [declaration] is based on, in the field of a local class
     * or in the parameter of a lifted local function. [container] is the local class or the local function before the lifting.
     */
    open fun capturedValueBaseName(declaration: IrValueDeclaration, container: IrDeclaration): Name = declaration.name

    protected open fun IrClass.getConstructorsThatCouldCaptureParamsWithoutFieldCreating(): Iterable<IrConstructor> =
        listOfNotNull(primaryConstructor)

    /**
     * The name of the field or of the parameter for the captured [declaration] that is not in [usedNames], which it is added to.
     */
    fun suggestNameForCapturedValue(
        declaration: IrValueDeclaration,
        usedNames: MutableSet<String>,
        isExplicitLocalFunction: Boolean = false,
        baseName: Name = declaration.name,
    ): Name {
        if (declaration is IrValueParameter) {
            if (declaration.name.asString() == "<this>" && declaration.kind == IrParameterKind.DispatchReceiver) {
                return findFirstUnusedName("this\$0", usedNames) {
                    "this\$$it"
                }
            } else if (declaration.name.asString() == "<this>" && declaration.kind == IrParameterKind.ExtensionReceiver) {
                val parentNameSuffix = declaration.parentNameSuffixForExtensionReceiver
                return findFirstUnusedName("\$this_$parentNameSuffix", usedNames) {
                    "\$this_$parentNameSuffix\$$it"
                }
            } else if (declaration.isCapturedReceiver()) {
                val baseName = declaration.name.asString().removePrefix(CAPTURED_RECEIVER_PREFIX)
                return findFirstUnusedName("\$this_$baseName", usedNames) {
                    "\$this_$baseName\$$it"
                }
            }
        }

        val base = if (baseName.isSpecial) {
            baseName.asStringStripSpecialMarkers()
        } else {
            baseName.asString()
        }

        return if (isExplicitLocalFunction && declaration is IrVariable) {
            findFirstUnusedName(base, usedNames) {
                "$base$$it"
            }
        } else {
            findFirstUnusedName(base.synthesizedString, usedNames) {
                "$base$$it".synthesizedString
            }
        }
    }

    private inline fun findFirstUnusedName(initialName: String, usedNames: MutableSet<String>, nextName: (Int) -> String): Name {
        var chosen = initialName
        var suffix = 0
        while (!usedNames.add(chosen))
            chosen = nextName(++suffix)
        return Name.identifier(chosen)
    }

    private val CAPTURED_RECEIVER_PREFIX = "\$this\$"

    private fun IrValueParameter.isCapturedReceiver(): Boolean =
        name.asString().startsWith(CAPTURED_RECEIVER_PREFIX)

    private val IrValueParameter.parentNameSuffixForExtensionReceiver: String
        get() {
            val parentFun = parent as? IrSimpleFunction
                ?: throw AssertionError("Extension receiver parent is not a simple function: ${parent.render()}")
            val correspondingProperty = parentFun.correspondingPropertySymbol?.owner
            return when {
                correspondingProperty != null ->
                    correspondingProperty.name.asStringStripSpecialMarkers()
                else ->
                    parentFun.name.asStringStripSpecialMarkers()
            }
        }

    abstract class LocalContext {
        val capturedTypeParameterToTypeParameter: MutableMap<IrTypeParameter, IrTypeParameter> = mutableMapOf()

        // By the time typeRemapper is used, the map will be already filled
        val typeRemapper = IrTypeParameterRemapper(capturedTypeParameterToTypeParameter)

        val ownTypeParameterMap: MutableMap<IrTypeParameter, IrTypeParameter> = mutableMapOf()

        // By the time ownTypeParameterRemapper is used, the map will be already filled
        val ownTypeParameterRemapper = IrTypeParameterRemapper(ownTypeParameterMap)

        abstract val sourceFileWhenInlined: IrFileEntry?

        /**
         * @return the expression to get the value for given declaration, or `null` if [IrGetValue] should be used.
         */
        abstract fun irGet(startOffset: Int, endOffset: Int, valueDeclaration: IrValueDeclaration): IrExpression?
    }

    abstract class LocalContextWithClosureAsParameters(
        override val sourceFileWhenInlined: IrFileEntry?,
    ) : LocalContext() {

        abstract val declaration: IrFunction
        abstract val transformedDeclaration: IrFunction

        val capturedValueToParameter: MutableMap<IrValueDeclaration, IrValueParameter> = mutableMapOf()

        override fun irGet(startOffset: Int, endOffset: Int, valueDeclaration: IrValueDeclaration): IrExpression? {
            val parameter = capturedValueToParameter[valueDeclaration] ?: return null

            return IrGetValueImpl(startOffset, endOffset, parameter.type, parameter.symbol)
        }
    }

    class LocalFunctionContext(
        override val declaration: IrSimpleFunction,
        sourceFileWhenInlined: IrFileEntry?,
    ) :
        LocalContextWithClosureAsParameters(sourceFileWhenInlined) {
        lateinit var closure: Closure

        override lateinit var transformedDeclaration: IrSimpleFunction
    }

    private class LocalClassConstructorContext(
        override val declaration: IrConstructor,
        val inInlineFunctionScope: Boolean,
        sourceFileWhenInlined: IrFileEntry?,
    ) :
        LocalContextWithClosureAsParameters(sourceFileWhenInlined) {
        override lateinit var transformedDeclaration: IrConstructor
    }

    private class PotentiallyUnusedField {
        var symbolIfUsed: IrFieldSymbol? = null
            private set

        val symbol: IrFieldSymbol
            get() = symbolIfUsed ?: IrFieldSymbolImpl().also { symbolIfUsed = it }
    }

    private inner class LocalClassContext(
        val declaration: IrClass,
        val inPublicInlineScope: Boolean,
        val constructorContext: LocalContext?,
        override val sourceFileWhenInlined: IrFileEntry?,
    ) : LocalContext() {
        val numberOfOwnTypeParameters = declaration.typeParameters.size
        lateinit var closure: Closure

        // NOTE: This map is iterated over in `rewriteClassMembers` and we're relying on
        // the deterministic iteration order that `mutableMapOf` provides.
        val capturedValueToField: MutableMap<IrValueDeclaration, PotentiallyUnusedField> = mutableMapOf()

        override fun irGet(startOffset: Int, endOffset: Int, valueDeclaration: IrValueDeclaration): IrExpression? {
            // TODO: this used to be a hack for the JVM bytecode inliner (which misbehaved when inline lambdas had no fields),
            //  but it's no longer necessary. It is only here for backwards compatibility with old kotlinc versions
            //  and can be removed, probably in 1.9.
            if (!forceFieldsForInlineCaptures || !valueDeclaration.isInlineDeclaration()) {
                // We're in the initializer scope, which will be moved to a primary constructor later.
                // Thus we can directly use that constructor's context and read from a parameter instead of a field.
                constructorContext?.irGet(startOffset, endOffset, valueDeclaration)?.let { return it }
            }

            val field = capturedValueToField[valueDeclaration] ?: return null
            val receiver = declaration.thisReceiver!!
            return IrGetFieldImpl(
                startOffset, endOffset, field.symbol, valueDeclaration.type,
                receiver = IrGetValueImpl(startOffset, endOffset, receiver.type, receiver.symbol)
            )
        }

        private fun IrValueDeclaration.isInlineDeclaration() =
            this is IrValueParameter && parent.let { it is IrFunction && it.isInline } && isInlineParameter()
    }

    private class LocalClassMemberContext(val member: IrDeclaration, val classContext: LocalClassContext) : LocalContext() {
        override val sourceFileWhenInlined
            get() = classContext.sourceFileWhenInlined

        override fun irGet(startOffset: Int, endOffset: Int, valueDeclaration: IrValueDeclaration): IrExpression? {
            val field = classContext.capturedValueToField[valueDeclaration] ?: return null
            // This lowering does not process accesses to outer `this`.
            val receiver = (if (member is IrFunction) member.dispatchReceiverParameter else classContext.declaration.thisReceiver)
                ?: error("No dispatch receiver parameter for ${member.render()}")
            return IrGetFieldImpl(
                startOffset, endOffset, field.symbol, valueDeclaration.type,
                receiver = IrGetValueImpl(startOffset, endOffset, receiver.type, receiver.symbol)
            )
        }
    }

    private fun LocalContext.remapType(type: IrType): IrType {
        if (capturedTypeParameterToTypeParameter.isEmpty()) return type
        return typeRemapper.remapType(type)
    }

    private fun LocalContext.remapAllTypes(body: IrBody) {
        if (capturedTypeParameterToTypeParameter.isEmpty()) return
        body.remapTypes(typeRemapper)
    }

    private fun LocalContext.remapOnlyOwnTypeParameters(body: IrBody) {
        if (ownTypeParameterMap.isEmpty()) return
        body.remapTypes(ownTypeParameterRemapper)
    }

    private inner class LocalDeclarationsTransformer(
        val irElement: IrElement, val container: IrDeclaration,
        val transformedDeclarations: MutableMap<IrSymbolOwner, IrDeclaration>,
        val newParameterToCaptured: MutableMap<IrValueParameter, IrValueSymbol>,
        val newParameterToOld: MutableMap<IrValueParameter, IrValueParameter>,
        val oldParameterToNew: MutableMap<IrValueParameter, IrValueParameter>,
        val closestParent: IrDeclarationParent? = null,
        val dontCaptureOutsideOfContainer: Boolean = false,
    ) {
        val localFunctions: MutableMap<IrFunction, LocalFunctionContext> = LinkedHashMap()
        val localClasses: MutableMap<IrClass, LocalClassContext> = LinkedHashMap()
        val localClassConstructors: MutableMap<IrConstructor, LocalClassConstructorContext> = LinkedHashMap()

        val IrFunction.transformed: IrFunction?
            get() = transformedDeclarations[this] as IrFunction?

        fun lowerLocalDeclarations() {
            collectLocalDeclarations()
            if (localFunctions.isEmpty() && localClasses.isEmpty() && (skipsBodiesWithoutLocalDeclarations || transformedDeclarations.isEmpty())) return

            collectClosureForLocalDeclarations()

            transformDeclarations()

            rewriteDeclarations()
        }

        private inner class FunctionBodiesRewriter(val localContext: LocalContext?) : IrElementTransformerVoid() {
            override fun visitClass(declaration: IrClass) =
                localClasses[declaration]?.declaration
                    ?: visitMember(declaration)
                    ?: super.visitClass(declaration)

            override fun visitFunction(declaration: IrFunction): IrStatement =
                if (declaration in localFunctions) {
                    declaration.transformed?.apply {
                        this.acceptChildren(SetDeclarationsParentVisitor, this)
                    } ?: error("No transformed function for local function")
                } else {
                    visitMember(declaration) ?: super.visitFunction(declaration)
                }

            override fun visitAnonymousInitializer(declaration: IrAnonymousInitializer): IrStatement =
                visitWithTheSingleConstructorContext(declaration)
                    ?: visitMember(declaration)
                    ?: super.visitAnonymousInitializer(declaration)

            override fun visitField(declaration: IrField): IrStatement =
                visitWithTheSingleConstructorContext(declaration)
                    ?: visitMember(declaration)
                    ?: super.visitField(declaration)

            private fun visitMember(declaration: IrDeclaration): IrStatement? =
                if (localContext is LocalClassContext && declaration.parent == localContext.declaration) {
                    val classMemberLocalContext = LocalClassMemberContext(declaration, localContext)
                    declaration.apply { transformChildrenVoid(FunctionBodiesRewriter(classMemberLocalContext)) }
                } else {
                    null
                }

            private fun visitWithTheSingleConstructorContext(declaration: IrDeclaration): IrStatement? {
                return if (localContext is LocalClassContext && declaration.parent == localContext.declaration) {
                    val constructorContext = localContext.constructorContext ?: return null
                    declaration.apply { transformChildrenVoid(FunctionBodiesRewriter(constructorContext)) }
                } else {
                    null
                }
            }

            override fun visitConstructor(declaration: IrConstructor): IrStatement {
                // Body is transformed separately. See loop over constructors in rewriteDeclarations().

                val constructorContext = localClassConstructors[declaration] ?: return super.visitConstructor(declaration)
                return constructorContext.transformedDeclaration.apply {
                    if (!context.configuration.languageVersionSettings.getFlag(AnalysisFlags.headerMode)) {
                        checkNotNull(declaration.body)
                    }
                    this.body = declaration.body

                    declaration.parameters.filter { it.defaultValue != null }.forEach { argument ->
                        oldParameterToNew[argument]!!.defaultValue = argument.defaultValue
                    }
                    acceptChildren(SetDeclarationsParentVisitor, this)
                }
            }

            override fun visitGetValue(expression: IrGetValue): IrExpression {
                val declaration = expression.symbol.owner

                localContext?.irGet(expression.startOffset, expression.endOffset, declaration)?.let {
                    return it
                }

                oldParameterToNew[declaration]?.let {
                    return IrGetValueImpl(expression.startOffset, expression.endOffset, it.type, it.symbol)
                }

                return expression
            }

            override fun visitSetValue(expression: IrSetValue): IrExpression {
                expression.transformChildrenVoid(this)

                val declaration = expression.symbol.owner
                oldParameterToNew[declaration]?.let {
                    return IrSetValueImpl(
                        expression.startOffset,
                        expression.endOffset,
                        it.type,
                        it.symbol,
                        expression.value,
                        expression.origin
                    )
                }
                return expression
            }

            override fun visitCall(expression: IrCall): IrExpression {
                expression.transformChildrenVoid(this)

                val oldCallee = expression.symbol.owner
                val newCallee = (oldCallee.transformed ?: return expression) as IrSimpleFunction

                return createNewCall(expression, newCallee).fillArguments2(expression, newCallee)
            }

            override fun visitConstructorCall(expression: IrConstructorCall): IrExpression {
                expression.transformChildrenVoid(this)

                val oldCallee = expression.symbol.owner
                val newCallee = (oldCallee.transformed ?: return expression) as IrConstructor

                return IrConstructorCallImpl.fromSymbolOwner(
                    expression.startOffset, expression.endOffset,
                    expression.type,
                    newCallee.symbol,
                    newCallee.parentAsClass.typeParameters.size,
                    expression.origin
                ).also {
                    var tpIndex = 0
                    for (typeArgument in expression.typeArguments) {
                        it.typeArguments[tpIndex++] = typeArgument
                    }
                    if (remapCapturedTypesInExtractedLocalDeclarations) {
                        val contextTypeParameters = localClasses[oldCallee.constructedClass]?.closure?.capturedTypeParameters ?: emptyList()
                        for (contextTP in contextTypeParameters) {
                            it.typeArguments[tpIndex++] = contextTP.defaultType
                        }
                    }
                }.fillArguments2(expression, newCallee)
            }

            override fun visitDelegatingConstructorCall(expression: IrDelegatingConstructorCall): IrExpression {
                expression.transformChildrenVoid(this)

                val oldCallee = expression.symbol.owner
                val newCallee = transformedDeclarations[oldCallee] as IrConstructor? ?: return expression

                return IrDelegatingConstructorCallImpl(
                    expression.startOffset, expression.endOffset,
                    context.irBuiltIns.unitType,
                    newCallee.symbol,
                    typeArgumentsCount = expression.typeArguments.size,
                ).also {
                    it.fillArguments2(expression, newCallee)
                    it.copyTypeArgumentsFrom(expression)
                }
            }

            private fun <T : IrMemberAccessExpression<*>> T.fillArguments2(
                oldExpression: IrMemberAccessExpression<*>,
                newTarget: IrFunction,
            ): T {
                val transformedNewTargetParameters = newTarget.parameters.map { newValueParameterDeclaration ->
                    val oldParameter = newParameterToOld[newValueParameterDeclaration]

                    if (oldParameter != null) {
                        oldExpression.arguments[oldParameter.indexInParameters]
                    } else {
                        // The callee expects captured value as argument.
                        val capturedValueSymbol =
                            newParameterToCaptured[newValueParameterDeclaration]
                                ?: throw AssertionError("Non-mapped parameter $newValueParameterDeclaration")

                        replacedCapturedValue(oldExpression.startOffset, oldExpression.endOffset, capturedValueSymbol)
                    }

                }
                arguments.assignFrom(transformedNewTargetParameters)

                return this
            }

            private fun replacedCapturedValue(startOffset: Int, endOffset: Int, capturedValueSymbol: IrValueSymbol): IrExpression {
                val capturedValue = capturedValueSymbol.owner
                localContext?.irGet(startOffset, endOffset, capturedValue)?.let { return it }
                val replacementSymbol = getReplacementSymbolForCaptured(
                    container, oldParameterToNew[capturedValue]?.symbol ?: capturedValueSymbol
                )
                return IrGetValueImpl(startOffset, endOffset, replacementSymbol)
            }

            override fun visitFunctionReference(expression: IrFunctionReference): IrExpression {
                expression.transformChildrenVoid(this)

                val oldCallee = expression.symbol.owner
                val newCallee = oldCallee.transformed ?: return expression
                val newReflectionTarget = expression.reflectionTarget?.run { owner.transformed ?: owner }

                val typeParameters = if (newCallee is IrConstructor)
                    newCallee.parentAsClass.typeParameters
                else
                    newCallee.typeParameters
                return IrFunctionReferenceImpl(
                    expression.startOffset, expression.endOffset,
                    expression.type, // TODO functional type for transformed descriptor
                    newCallee.symbol,
                    typeArgumentsCount = typeParameters.size,
                    reflectionTarget = newReflectionTarget?.symbol,
                    origin = expression.origin
                ).also {
                    it.fillArguments2(expression, newCallee)
                    it.setLocalTypeArguments(oldCallee)
                    it.copyTypeArgumentsFrom(expression, shift = typeParameters.size - expression.typeArguments.size)
                    it.copyAttributes(expression)
                }
            }

            // note: we don't need to upgrade property references as properties are not moved by the lowering
            override fun visitRichFunctionReference(expression: IrRichFunctionReference): IrExpression {
                val oldInvokeFunction = expression.invokeFunction
                expression.transformChildrenVoid(this)
                expression.reflectionTargetSymbol = expression.reflectionTargetSymbol?.run { owner.transformed ?: owner }?.symbol
                val newInvokeFunction = oldInvokeFunction.transformed as IrSimpleFunction?
                if (newInvokeFunction != null) {
                    expression.invokeFunction = newInvokeFunction
                    val parent = newInvokeFunction.parent
                    newInvokeFunction.parent = (parent as? IrFunction)?.transformed ?: parent
                    val capturedValues = newInvokeFunction.parameters.mapNotNull { newParameterToCaptured[it] }
                    val capturedValueExpressions = capturedValues.map { capturedValueSymbol ->
                        replacedCapturedValue(UNDEFINED_OFFSET, UNDEFINED_OFFSET, capturedValueSymbol)
                    }
                    expression.boundValues.addAll(0, capturedValueExpressions)
                }
                return expression
            }

            override fun visitReturn(expression: IrReturn): IrExpression {
                expression.transformChildrenVoid(this)

                val oldReturnTarget = expression.returnTargetSymbol.owner as? IrFunction ?: return expression
                val newReturnTarget = oldReturnTarget.transformed ?: return expression

                return IrReturnImpl(
                    expression.startOffset, expression.endOffset,
                    context.irBuiltIns.nothingType,
                    newReturnTarget.symbol, expression.value
                )
            }

            override fun visitRawFunctionReference(expression: IrRawFunctionReference): IrExpression {
                expression.transformChildrenVoid(this)

                val oldFunction = expression.symbol.owner
                val newFunction = oldFunction.transformed
                if (newFunction != null) {
                    expression.symbol = newFunction.symbol
                }
                return expression
            }

            override fun visitDeclarationReference(expression: IrDeclarationReference): IrExpression {
                if (expression.symbol.owner in transformedDeclarations) {
                    TODO("Unsupported reference type ${expression::class} for local declaration")
                }
                return super.visitDeclarationReference(expression)
            }

            override fun visitDeclaration(declaration: IrDeclarationBase): IrStatement {
                if (declaration in transformedDeclarations) {
                    TODO()
                }
                return super.visitDeclaration(declaration)
            }
        }

        private inner class LocalClassTypeParameterRemapper(currentLocalClass: LocalClassContext?) : IrTypeParameterRemapper(
            currentLocalClass?.capturedTypeParameterToTypeParameter ?: emptyMap()
        ) {
            override fun remapTypeOrNull(type: IrType): IrType? {
                if (type !is IrSimpleType) return super.remapTypeOrNull(type)
                val referencedLocalClass = localClasses[type.classifier.owner]
                    ?: return super.remapTypeOrNull(type)
                val capturedTypeParameters = referencedLocalClass.closure.capturedTypeParameters

                // Normally, types with local class classifiers produced by the frontend already include the enclosing
                // type parameters as type arguments, so we don't have to override `remapType` here.
                //
                // (As a side note: yes, this means that the number of type arguments may be greater
                // than the number of a class's type parameters, and it's completely normal.)
                //
                // However, there is a bug in the K1 frontend (KT-57094) when there may be types where it is not
                // the case, and types with local class classifiers only contain arguments for the class's own type
                // parameters.
                // We should be able to consume KLIBs produced by K1, so we have to handle this here,
                // correcting the K1's mistake.
                val newTypeArguments = type.arguments.take(referencedLocalClass.numberOfOwnTypeParameters) +
                        capturedTypeParameters.map { it.defaultType }
                val correctedType = IrSimpleTypeImpl(
                    type.classifier,
                    type.nullability,
                    newTypeArguments,
                    type.annotations,
                )
                return super.remapTypeOrNull(correctedType)
            }
        }

        private fun rewriteFunctionBody(irDeclaration: IrElement, localContext: LocalContext?) {
            irDeclaration.transformChildrenVoid(FunctionBodiesRewriter(localContext))
        }

        private fun rewriteClassMembers(irClass: IrClass, localClassContext: LocalClassContext) {
            val constructors = irClass.declarations.filterIsInstance<IrConstructor>()

            irClass.transformChildrenVoid(FunctionBodiesRewriter(localClassContext))

            // NOTE: if running before InitializersLowering, we can instead look for constructors that have
            //   IrInstanceInitializerCall. However, Native runs these two lowerings in opposite order.
            val constructorsByDelegationKinds: Map<ConstructorDelegationKind, List<LocalClassConstructorContext>> = constructors
                .asSequence()
                .map { localClassConstructors[it]!! }
                .groupBy { it.declaration.delegationKind(context) }

            val constructorsCallingSuper = constructorsByDelegationKinds[ConstructorDelegationKind.CALLS_SUPER].orEmpty()

            if (constructorsCallingSuper.isEmpty() && constructorsByDelegationKinds[ConstructorDelegationKind.PARTIAL_LINKAGE_ERROR] == null) {
                assert(irClass.origin.isSynthetic) { "Expected at least one constructor calling super; class: ${irClass.render()}" }
                return
            }

            val usedCaptureFields = createFieldsForCapturedValues(localClassContext)
            irClass.declarations += usedCaptureFields

            irClass.capturedFields = (irClass.capturedFields ?: emptyList()) + usedCaptureFields

            for (constructorContext in constructorsCallingSuper) {
                val blockBody = constructorContext.declaration.body as? IrBlockBody
                    ?: throw AssertionError("Unexpected constructor body: ${constructorContext.declaration.body}")

                // NOTE: It's important to set the fields for captured values in the same order as the arguments,
                // since `AnonymousObjectTransformer` relies on this ordering.
                blockBody.statements.addAll(
                    0,
                    localClassContext.capturedValueToField.mapNotNull { [capturedValue, field] ->
                        val symbol = field.symbolIfUsed ?: return@mapNotNull null
                        IrSetFieldImpl(
                            UNDEFINED_OFFSET, UNDEFINED_OFFSET, symbol,
                            IrGetValueImpl(UNDEFINED_OFFSET, UNDEFINED_OFFSET, irClass.thisReceiver!!.symbol),
                            constructorContext.irGet(UNDEFINED_OFFSET, UNDEFINED_OFFSET, capturedValue)!!,
                            context.irBuiltIns.unitType,
                            IrStatementOrigin.STATEMENT_ORIGIN_INITIALIZER_OF_FIELD_FOR_CAPTURED_VALUE
                        )
                    }
                )
            }
        }

        private fun rewriteDeclarations() {
            localFunctions.values.forEach {
                rewriteFunctionBody(it.declaration, it)
            }

            localClassConstructors.values.forEach { constructorContext ->
                rewriteFunctionBody(constructorContext.declaration, constructorContext)

                if (!constructorContext.declaration.isPrimary) return@forEach

                constructorContext.declaration.constructedClass.declarations
                    .filterIsInstance<IrAnonymousInitializer>()
                    .forEach { rewriteFunctionBody(it, constructorContext) }
            }

            localClasses.values.forEach {
                rewriteClassMembers(it.declaration, it)
            }

            if (remapCapturedTypesInExtractedLocalDeclarations && localClasses.values.any { it.closure.capturedTypeParameters.isNotEmpty() }) {
                // Inside local classes, remap captured type parameters to their newly introduced explicit type parameters
                irElement.accept(
                    @Suppress("PARAMETER_NAME_CHANGED_ON_OVERRIDE")
                    object : IrTypeTransformer<Unit, LocalClassContext?>() {
                        override fun visitElement(element: IrElement, currentLocalClass: LocalClassContext?) {
                            element.acceptChildren(this, currentLocalClass)
                        }

                        override fun visitClass(declaration: IrClass, currentLocalClass: LocalClassContext?) {
                            val newLocalClassContext = localClasses[declaration]
                            if (newLocalClassContext == null && declaration.isLocalNotInner()) {
                                compilationException("Encountered a local class not previously collected", declaration)
                            }
                            super.visitClass(declaration, newLocalClassContext ?: currentLocalClass)
                        }

                        override fun <Type : IrType?> transformTypeRecursively(
                            container: IrElement,
                            type: Type,
                            currentLocalClass: LocalClassContext?,
                        ): Type {
                            @Suppress("UNCHECKED_CAST")
                            return type?.let { LocalClassTypeParameterRemapper(currentLocalClass).remapType(it) } as Type
                        }
                    },
                    null,
                )
            }

            rewriteFunctionBody(irElement, null)
        }

        private fun createNewCall(oldCall: IrCall, newCallee: IrSimpleFunction) =
            IrCallImpl(
                oldCall.startOffset, oldCall.endOffset,
                oldCall.type,
                newCallee.symbol,
                typeArgumentsCount = newCallee.typeParameters.size,
                origin = oldCall.origin,
                superQualifierSymbol = oldCall.superQualifierSymbol
            ).also {
                it.setLocalTypeArguments(oldCall.symbol.owner)
                it.copyTypeArgumentsFrom(oldCall, shift = newCallee.typeParameters.size - oldCall.typeArguments.size)
            }

        private fun IrMemberAccessExpression<*>.setLocalTypeArguments(callee: IrFunction) {
            val context = localFunctions[callee] ?: return
            for ([outerTypeParameter, innerTypeParameter] in context.capturedTypeParameterToTypeParameter) {
                // TODO: remap default type!
                this.typeArguments[innerTypeParameter.index] = outerTypeParameter.defaultType
            }
        }

        private fun transformDeclarations() {
            localFunctions.values.forEach {
                createTransformedSimpleFunction(it)
            }

            // After lifting local functions, local functions created for unbound symbols are duplicates of the lifted local functions.
            // They cause exceptions, because they do not have function bodies. We have to clean them up here.
            container.fileOrNull?.let { cleanUpLocalFunctionsForUnboundSymbols(it) }

            localClasses.values.forEach {
                it.declaration.isOriginallyLocalDeclaration = true
                it.declaration.visibility = visibilityPolicy.forClass(it.declaration, it.inPublicInlineScope)
                processLocalClass(it.declaration, it.inPublicInlineScope)
                it.closure.capturedValues.associateTo(it.capturedValueToField) { capturedValue ->
                    capturedValue.owner to PotentiallyUnusedField()
                }
                it.declaration.sourceFileWhenInlined = it.sourceFileWhenInlined
                if (remapCapturedTypesInExtractedLocalDeclarations) {
                    val capturedTypeParameters = it.closure.capturedTypeParameters
                    val newTypeParameters = it.declaration.copyTypeParameters(capturedTypeParameters)
                    it.capturedTypeParameterToTypeParameter.putAll(capturedTypeParameters.zip(newTypeParameters))
                }
            }

            localClassConstructors.values.forEach {
                createTransformedConstructorDeclaration(it)
            }

            // Transformed local functions replace their originals in the IR tree during `rewriteDeclarations()`,
            // so parents captured from the original declarations must be remapped to the transformed ones.
            // Otherwise declarations nested inside a transformed function keep dangling references to the replaced
            // original until `LocalDeclarationPopupLowering` moves them to their final container.
            patchParents()
        }

        private fun patchParents() {
            localFunctions.values.forEach {
                val newDeclaration = it.transformedDeclaration
                (newDeclaration.parent as? IrFunction)?.transformed?.let { newParent -> newDeclaration.parent = newParent }
            }
            localClasses.values.forEach {
                val declaration = it.declaration
                (declaration.parent as? IrFunction)?.transformed?.let { newParent -> declaration.parent = newParent }
            }
        }

        /**
         * This function removes [IrFunction]s created by `Fir2IrDeclarationStorage.fillUnboundSymbols()` to handle the code fragment
         * in the middle of code compiler of `KaCompilerFacility`. This function assumes two things about such [IrFunction]
         *  1. It is added to [IrClass] with [IrDeclarationOrigin.FILE_CLASS], [IrDeclarationOrigin.JVM_MULTIFILE_CLASS],
         *   or [IrDeclarationOrigin.SYNTHETIC_FILE_CLASS], so [IrDeclarationParent.isFacadeClass] is `true`.
         *  2. It has [IrDeclarationOrigin.FILLED_FOR_UNBOUND_SYMBOL] for its origin.
         */
        private fun cleanUpLocalFunctionsForUnboundSymbols(irFile: IrFile) {
            val fileClass = irFile.declarations.singleOrNull { it is IrClass && it.isFacadeClass } as? IrClass ?: return

            // Drop local functions with `IrDeclarationOrigin.FILLED_FOR_UNBOUND_SYMBOL`.
            fileClass.declarations.removeAll { declaration ->
                declaration is IrFunction && declaration.origin == IrDeclarationOrigin.FILLED_FOR_UNBOUND_SYMBOL
                        && declaration.visibility == DescriptorVisibilities.LOCAL
            }
        }

        private fun createTransformedSimpleFunction(localFunctionContext: LocalFunctionContext) {
            val oldDeclaration = localFunctionContext.declaration
            if (oldDeclaration.dispatchReceiverParameter != null) {
                throw AssertionError("local functions must not have dispatch receiver")
            }

            // TODO: consider using fields to access the closure of enclosing class.
            val (capturedValues, capturedTypeParameters) = localFunctionContext.closure

            val newDeclaration = context.irFactory.buildFun {
                updateFrom(oldDeclaration)
                name = nameOfLiftedFunction(oldDeclaration)
                visibility = visibilityPolicy.forSimpleFunction(oldDeclaration)
                modality = Modality.FINAL
            }

            localFunctionContext.transformedDeclaration = newDeclaration

            // Inline lambdas wouldn't be popped up (see visitRichFunctionReference in LocalDeclarationPopupLowering),
            // so we don't need to capture types in them, as they would be anyway available in scope.
            val newTypeParameters =
                if (oldDeclaration.origin == IrDeclarationOrigin.INLINE_LAMBDA) emptyList()
                else newDeclaration.copyTypeParameters(capturedTypeParameters)
            localFunctionContext.capturedTypeParameterToTypeParameter.putAll(
                capturedTypeParameters.zip(newTypeParameters)
            )
            newDeclaration.copyTypeParametersFrom(oldDeclaration, parameterMap = localFunctionContext.capturedTypeParameterToTypeParameter)
            val ownTypeParameterMap = oldDeclaration.typeParameters.zip(newDeclaration.typeParameters.drop(newTypeParameters.size)).toMap()
            localFunctionContext.ownTypeParameterMap.putAll(ownTypeParameterMap)
            localFunctionContext.capturedTypeParameterToTypeParameter.putAll(ownTypeParameterMap)
            // Type parameters of oldDeclaration may depend on captured type parameters, so deal with that after copying.
            newDeclaration.typeParameters.drop(newTypeParameters.size).forEach { tp ->
                tp.superTypes = tp.superTypes.memoryOptimizedMap { localFunctionContext.remapType(it) }
            }

            newDeclaration.parent = oldDeclaration.parent
            newDeclaration.returnType = localFunctionContext.remapType(oldDeclaration.returnType)
            newDeclaration.copyAttributes(oldDeclaration)
            newDeclaration.isOriginallyLocalDeclaration = true

            newDeclaration.parameters = createTransformedValueParameters(
                capturedValues, localFunctionContext, oldDeclaration, newDeclaration,
                isExplicitLocalFunction = oldDeclaration.origin == IrDeclarationOrigin.LOCAL_FUNCTION
            )
            newDeclaration.recordTransformedValueParameters(localFunctionContext)

            newDeclaration.annotations = oldDeclaration.annotations
            newDeclaration.sourceFileWhenInlined = localFunctionContext.sourceFileWhenInlined
            newDeclaration.customNameInReflection = oldDeclaration.name

            newDeclaration.body = oldDeclaration.body
            if (remapCapturedTypesInExtractedLocalDeclarations) {
                newDeclaration.body?.let { localFunctionContext.remapAllTypes(it) }
            } else {
                newDeclaration.body?.let { localFunctionContext.remapOnlyOwnTypeParameters(it) }
            }

            for (argument in oldDeclaration.parameters) {
                val body = argument.defaultValue ?: continue
                if (remapCapturedTypesInExtractedLocalDeclarations) {
                    localFunctionContext.remapAllTypes(body)
                } else {
                    localFunctionContext.remapOnlyOwnTypeParameters(body)
                }
                oldParameterToNew[argument]!!.defaultValue = body
            }

            transformedDeclarations[oldDeclaration] = newDeclaration
        }

        private fun createTransformedValueParameters(
            capturedValues: List<IrValueSymbol>,
            localFunctionContext: LocalContext,
            oldDeclaration: IrFunction,
            newDeclaration: IrFunction,
            isExplicitLocalFunction: Boolean = false,
        ): List<IrValueParameter> {
            val transformedParameters = oldDeclaration.parameters.map { param ->
                param.copyTo(
                    newDeclaration,
                    type = localFunctionContext.remapType(param.type),
                    varargElementType = param.varargElementType?.let { localFunctionContext.remapType(it) },
                    // The original default values are moved and remapped later.
                    defaultValue = null,
                ).also {
                    newParameterToOld.putAbsentOrSame(it, param)
                }
            }

            val generatedNames = mutableSetOf<String>()
            val parametersForCapturedValues = capturedValues.map { capturedValue ->
                val p = capturedValue.owner
                buildValueParameter(newDeclaration) {
                    // The offsets must be UNDEFINED because a local declaration could've been inlined from another file with its own file entry
                    startOffset = UNDEFINED_OFFSET
                    endOffset = UNDEFINED_OFFSET
                    origin =
                        if (p is IrValueParameter &&
                            p.kind in listOf(IrParameterKind.DispatchReceiver, IrParameterKind.ExtensionReceiver) &&
                            newDeclaration is IrConstructor
                        ) BOUND_RECEIVER_PARAMETER
                        else BOUND_VALUE_PARAMETER
                    name = suggestNameForCapturedValue(
                        p, generatedNames, isExplicitLocalFunction = isExplicitLocalFunction, baseName = capturedValueBaseName(p, oldDeclaration)
                    )
                    kind = IrParameterKind.Regular
                    type = localFunctionContext.remapType(p.type)
                    isCrossInline = (capturedValue as? IrValueParameterSymbol)?.owner?.isCrossinline == true
                    isNoinline = (capturedValue as? IrValueParameterSymbol)?.owner?.isNoinline == true
                }.also {
                    newParameterToCaptured[it] = capturedValue
                }
            }

            // For now, we must preserve the parameter kind order since the old API is still in use, and the bridge expects the canonical order.
            val capturedValuesStartIndex = transformedParameters.indexOfFirst { it.kind == IrParameterKind.Regular }
                .takeIf { it != -1 } ?: transformedParameters.size
            return buildList {
                addAll(transformedParameters)
                addAll(capturedValuesStartIndex, parametersForCapturedValues)
            }
        }

        private fun IrFunction.recordTransformedValueParameters(localContext: LocalContextWithClosureAsParameters) {
            parameters.forEach {
                val capturedValue = newParameterToCaptured[it]
                if (capturedValue != null) {
                    localContext.capturedValueToParameter[capturedValue.owner] = it
                }
            }

            parameters.forEach {
                val oldParameter = newParameterToOld[it]
                if (oldParameter != null) {
                    oldParameterToNew.putAbsentOrSame(oldParameter, it)
                }
            }
        }

        private fun createTransformedConstructorDeclaration(constructorContext: LocalClassConstructorContext) {
            val oldDeclaration = constructorContext.declaration

            val localClassContext = localClasses[oldDeclaration.parent]!!
            val capturedValues = localClassContext.closure.capturedValues

            // Restore context if constructor was cached
            oldDeclaration.capturedConstructor?.let { newDeclaration ->
                transformedDeclarations[oldDeclaration] = newDeclaration
                constructorContext.transformedDeclaration = newDeclaration
                newDeclaration.parameters.zip(capturedValues).forEach { [it, capturedValue] ->
                    newParameterToCaptured[it] = capturedValue
                }
                oldDeclaration.parameters.zip(newDeclaration.parameters).forEach { [v, it] ->
                    newParameterToOld.putAbsentOrSame(it, v)
                }
                newDeclaration.recordTransformedValueParameters(constructorContext)
                return
            }

            val newDeclaration = context.irFactory.buildConstructor {
                updateFrom(oldDeclaration)
                visibility = visibilityPolicy.forConstructor(oldDeclaration, constructorContext.inInlineFunctionScope)
                returnType = oldDeclaration.returnType
            }

            constructorContext.transformedDeclaration = newDeclaration

            newDeclaration.parent = localClassContext.declaration
            newDeclaration.copyTypeParametersFrom(oldDeclaration)

            oldDeclaration.parameters
                .firstOrNull { it.kind == IrParameterKind.DispatchReceiver || it.kind == IrParameterKind.ExtensionReceiver }
                ?.run { throw AssertionError("Local class constructor can't have $kind: ${ir2string(oldDeclaration)}") }

            newDeclaration.parameters = createTransformedValueParameters(
                capturedValues, localClassContext, oldDeclaration, newDeclaration
            )
            newDeclaration.recordTransformedValueParameters(constructorContext)

            newDeclaration.annotations = oldDeclaration.annotations

            newDeclaration.metadata = oldDeclaration.metadata

            transformedDeclarations[oldDeclaration] = newDeclaration
            oldDeclaration.capturedConstructor = newDeclaration
        }

        private fun createFieldsForCapturedValues(localClassContext: LocalClassContext): List<IrField> {
            val classDeclaration = localClassContext.declaration
            val generatedNames = mutableSetOf<String>()
            return localClassContext.capturedValueToField.mapNotNull { [capturedValue, field] ->
                val symbol = field.symbolIfUsed ?: return@mapNotNull null
                val origin = if (capturedValue is IrValueParameter && capturedValue.isCrossinline)
                    DECLARATION_ORIGIN_FIELD_FOR_CROSSINLINE_CAPTURED_VALUE
                else
                    DECLARATION_ORIGIN_FIELD_FOR_CAPTURED_VALUE
                context.irFactory.createField(
                    startOffset = classDeclaration.startOffset,
                    endOffset = classDeclaration.endOffset,
                    origin = origin,
                    name = suggestNameForCapturedValue(capturedValue, generatedNames, baseName = capturedValueBaseName(capturedValue, classDeclaration)),
                    visibility = visibilityPolicy.forCapturedField(capturedValue.symbol),
                    symbol = symbol,
                    type = capturedValue.type,
                    isFinal = true,
                    isStatic = false,
                    isExternal = false,
                ).also {
                    it.parent = classDeclaration
                }
            }
        }

        private fun <K, V> MutableMap<K, V>.putAbsentOrSame(key: K, value: V) {
            val current = this.getOrPut(key) { value }

            if (current != value) {
                error("$current != $value")
            }
        }

        private inline fun setClosures(block: (IrDeclaration) -> Closure) {
            localFunctions.forEach { [declaration, context] ->
                context.closure = block(declaration)
            }

            localClasses.forEach { [declaration, context] ->
                context.closure = block(declaration)
            }
        }

        private fun collectClosureForLocalDeclarations() {
            if (dontCaptureOutsideOfContainer) {
                val annotator = ClosureAnnotator(irElement, closureBuilders, closestParent = closestParent as? IrDeclaration)

                val rootCapturedValues = annotator.rootClosure.capturedValues.toSet()
                val rootCapturedTypeParameters = annotator.rootClosure.capturedTypeParameters.toSet()

                setClosures {
                    val closure = annotator.getClosure(it)
                    Closure(
                        closure.capturedValues - rootCapturedValues,
                        closure.capturedTypeParameters - rootCapturedTypeParameters,
                    )
                }
            } else {
                val annotator = ClosureAnnotator(irElement, container, closureBuilders)
                setClosures { annotator.getClosure(it) }
            }
        }

        private fun collectLocalDeclarations() {
            class Data(
                val isInInlineFunction: Boolean,
                val isInPublicInlineScope: Boolean,
                val sourceFileWhenInlined: IrFileEntry? = null,
            )

            irElement.accept(object : IrVisitor<Unit, Data>() {

                override fun visitElement(element: IrElement, data: Data) {
                    element.acceptChildren(this, data)
                }

                override fun visitInlinedFunctionBlock(inlinedBlock: IrInlinedFunctionBlock, data: Data) {
                    super.visitInlinedFunctionBlock(
                        inlinedBlock,
                        Data(
                            isInInlineFunction = inlinedBlock.isFunctionInlining(),
                            isInPublicInlineScope = inlinedBlock.inlinedFunctionSymbol?.owner?.isInPublicInlineScope ?: false,
                            sourceFileWhenInlined = inlinedBlock.inlinedFunctionFileEntry
                        )
                    )
                }

                override fun visitFunctionExpression(expression: IrFunctionExpression, data: Data) {
                    // TODO: For now IrFunctionExpression can only be encountered here if this was called from the inliner,
                    // then all IrFunctionExpression will be replaced by IrFunctionReferenceExpression.
                    // Don't forget to fix this when that replacement has been dropped.
                    // Also, a note: even if a lambda is not an inline one, there still cannot be a reference to it
                    // from an outside declaration, so it is safe to skip them here and correctly handle later, after the above conversion.
                    expression.function.acceptChildren(this, data)
                }

                override fun visitRichFunctionReference(expression: IrRichFunctionReference, data: Data) {
                    if (considerRichFunctionReferenceInvokeFunctionsAsLocal) {
                        super.visitRichFunctionReference(expression, data)
                    } else {
                        expression.boundValues.forEach { it.accept(this, data) }
                        expression.invokeFunction.acceptChildren(this, data)
                    }
                }

                override fun visitRichPropertyReference(expression: IrRichPropertyReference, data: Data) {
                    expression.boundValues.forEach { it.accept(this, data) }
                    expression.getterFunction.acceptChildren(this, data)
                    expression.setterFunction?.acceptChildren(this, data)
                }

                override fun visitSimpleFunction(declaration: IrSimpleFunction, data: Data) {
                    if (declaration.visibility == DescriptorVisibilities.LOCAL) {
                        localFunctions[declaration] = LocalFunctionContext(declaration, data.sourceFileWhenInlined)
                    }

                    val newData = Data(declaration.isInline, declaration.isInPublicInlineScope, data.sourceFileWhenInlined)
                    super.visitSimpleFunction(declaration, newData)
                }

                override fun visitConstructor(declaration: IrConstructor, data: Data) {
                    super.visitConstructor(declaration, data)

                    if (!declaration.constructedClass.isLocalNotInner()) return

                    localClassConstructors[declaration] =
                        LocalClassConstructorContext(declaration, data.inInlineFunctionScope, data.sourceFileWhenInlined)
                }

                override fun visitClass(declaration: IrClass, data: Data) {
                    super.visitClass(declaration, data)

                    if (!declaration.isLocalNotInner()) return

                    // If there are many non-delegating constructors, each copy of the initializer requires different remapping:
                    //   class C {
                    //     constructor() {}
                    //     constructor(x: Int) {}
                    //     val x = y // which constructor's parameter?
                    //   }
                    // TODO: this should ideally run after initializers are added to constructors, but that'd place
                    //   other restrictions on IR (e.g. after the initializers are moved you can no longer create fields
                    //   with initializers) which makes that hard to implement.
                    val constructorContext = declaration.getConstructorsThatCouldCaptureParamsWithoutFieldCreating()
                        .mapNotNull { localClassConstructors[it] }
                        .singleOrNull()

                    localClasses[declaration] =
                        LocalClassContext(declaration, data.inPublicInlineScope, constructorContext, data.sourceFileWhenInlined)
                }

                private val Data.inInlineFunctionScope: Boolean
                    get() = isInInlineFunction ||
                            generateSequence(container) { it.parent as? IrDeclaration }.any { it is IrFunction && it.isInline }

                private val Data.inPublicInlineScope: Boolean
                    get() = isInPublicInlineScope || container.isInPublicInlineScope
            }, Data(false, false, null))
        }
    }

    @JvmInline
    value class DeclarationKeyForScope private constructor(private val name: String) {
        companion object {
            fun createDeclarationKeyForScopeBySanitizedName(name: Name, nameSanitizer: (String) -> String): DeclarationKeyForScope =
                DeclarationKeyForScope(if (name.isSpecial) name.asString() else nameSanitizer(name.asString()))
        }
    }
}

// Local inner classes capture anything through outer
internal fun IrClass.isLocalNotInner(): Boolean = visibility == DescriptorVisibilities.LOCAL && !isInner
