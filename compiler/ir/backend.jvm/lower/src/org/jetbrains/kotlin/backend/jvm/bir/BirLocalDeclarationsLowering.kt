/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.bir

import org.jetbrains.kotlin.backend.common.lower.BOUND_RECEIVER_PARAMETER
import org.jetbrains.kotlin.backend.common.lower.BOUND_VALUE_PARAMETER
import org.jetbrains.kotlin.backend.common.lower.ConstructorDelegationKind
import org.jetbrains.kotlin.backend.common.lower.LocalDeclarationsLowering
import org.jetbrains.kotlin.backend.common.phaser.LoweringProfiler
import org.jetbrains.kotlin.backend.jvm.lower.JvmLocalDeclarationsLowering
import org.jetbrains.kotlin.backend.jvm.lower.JvmVisibilityPolicy
import org.jetbrains.kotlin.bir.*
import org.jetbrains.kotlin.config.AnalysisFlags
import org.jetbrains.kotlin.config.languageVersionSettings
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrFileEntry
import org.jetbrains.kotlin.ir.UNDEFINED_OFFSET
import org.jetbrains.kotlin.ir.capturedConstructor
import org.jetbrains.kotlin.ir.capturedFields
import org.jetbrains.kotlin.ir.customNameInReflection
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.IrInlinedFunctionBlock
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classifierOrFail
import org.jetbrains.kotlin.ir.types.defaultType
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.backend.jvm.isPublicAbi

/**
 * `JvmLocalDeclarationsLowering` on BIR.
 *
 * The local functions and classes come from the index, with the body of a declaration of the file that each of them is in.
 * Such a body is lowered as the IR lowering lowers it. A body without local functions and classes is not visited: the IR lowering
 * changes nothing in it, because nothing outside of a body refers to a local function or to a constructor of a local class of the body.
 *
 * The decisions that read only signatures are the ones of the IR lowering, called with the IR declarations.
 */
internal class BirLocalDeclarationsLowering(context: BirJvmContext) : BirLoweringPhase(context) {
    override val replaces: String get() = "JvmLocalDeclarationsLowering"

    private val irContext = context.irContext
    private val irBuiltIns = context.irBuiltIns
    private val irLowering = JvmLocalDeclarationsLowering(irContext)
    private val headerMode = irContext.configuration.languageVersionSettings.getFlag(AnalysisFlags.headerMode)

    private val localDeclarations: BirIndexKey<BirDeclaration> = BirIndexKey<BirDeclaration>(
        replaces,
        listOf(BirSimpleFunction::class.java, BirClass::class.java, BirConstructor::class.java),
        predicate = { declaration ->
            when (declaration) {
                is BirSimpleFunction -> declaration.visibility == DescriptorVisibilities.LOCAL
                is BirClass -> declaration.isLocalNotInner()
                is BirConstructor -> (declaration.treeParent as? BirClass)?.isLocalNotInner() == true
                else -> false
            }
        },
    ).also { context.keys += it }

    // The state that the IR lowering keeps for a file.
    private var closureBuilders = HashMap<BirDeclaration, BirClosureBuilder>()
    private var transformedDeclarations = HashMap<BirSymbolOwner, BirDeclaration>()
    private var newParameterToCaptured = HashMap<BirValueParameter, BirValueDeclaration>()
    private var newParameterToOld = HashMap<BirValueParameter, BirValueParameter>()
    private var oldParameterToNew = HashMap<BirValueDeclaration, BirValueParameter>()
    private var cleanedUp = false

    override fun lower(file: BirFile) {
        if (!session.mayHaveAny(localDeclarations)) return
        closureBuilders = HashMap()
        transformedDeclarations = HashMap()
        newParameterToCaptured = HashMap()
        newParameterToOld = HashMap()
        oldParameterToNew = HashMap()
        cleanedUp = false

        val transformers = LinkedHashMap<BirBody, LocalDeclarationsTransformer>()
        fun transformerOf(declaration: BirDeclaration): LocalDeclarationsTransformer? {
            val body = topBodyOf(declaration) ?: return null
            return transformers.getOrPut(body) { LocalDeclarationsTransformer(body, body.treeParent as BirDeclaration, file) }
        }
        // Functions are collected before the declarations inside them, classes and constructors after, as the IR lowering does.
        session.traverseInTreeOrder(
            localDeclarations,
            enter = { declaration ->
                if (declaration is BirSimpleFunction && !declaration.isHeldByReference()) {
                    transformerOf(declaration)?.collectFunction(declaration)
                }
                true
            },
            exit = { declaration ->
                when (declaration) {
                    is BirConstructor -> transformerOf(declaration)?.collectConstructor(declaration)
                    is BirClass -> transformerOf(declaration)?.collectClass(declaration)
                    else -> {}
                }
            },
        )
        if (countsElements) countElements(file, transformers)
        for (transformer in transformers.values) {
            transformer.lowerLocalDeclarations()
        }
    }

    private val countsElements = LoweringProfiler.enabled && System.getProperty("kotlin.bir.stats") == "true"

    /**
     * Counts the elements that the walks of the IR lowering visit, to compare the two implementations: the IR lowering walks
     * every body once, and three times a body with local declarations and every body after the first such body of the file.
     */
    private fun countElements(file: BirFile, transformers: Map<BirBody, LocalDeclarationsTransformer>) {
        fun sizeOf(element: BirElementBase): Long {
            var size = 0L
            object : BirVisitor() {
                override fun visitElement(element: BirElementBase) {
                    size++
                    element.acceptChildren(this)
                }
            }.visitElement(element)
            return size
        }

        var afterFirstLowered = false
        var bodies = 0L
        var inBodies = 0L
        var inLoweredBodies = 0L
        var inBodiesWalkedThreeTimes = 0L
        var inLocalFunctions = 0L
        object : BirVisitor() {
            override fun visitElement(element: BirElementBase) {
                if (element is BirBody) {
                    val size = sizeOf(element)
                    bodies++
                    inBodies += size
                    val transformer = transformers[element]
                    if (transformer != null) {
                        afterFirstLowered = true
                        inLoweredBodies += size
                        for (function in transformer.localFunctions.keys) inLocalFunctions += sizeOf(function)
                    }
                    if (afterFirstLowered) inBodiesWalkedThreeTimes += size
                } else {
                    element.acceptChildren(this)
                }
            }
        }.visitElement(file)
        LoweringProfiler.count("bir local declarations: elements of the file", sizeOf(file))
        LoweringProfiler.count("bir local declarations: bodies", bodies)
        LoweringProfiler.count("bir local declarations: bodies with local declarations", transformers.size.toLong())
        LoweringProfiler.count("bir local declarations: elements in bodies", inBodies)
        LoweringProfiler.count("bir local declarations: elements in bodies with local declarations", inLoweredBodies)
        LoweringProfiler.count("bir local declarations: elements in bodies that IR walks three times", inBodiesWalkedThreeTimes)
        LoweringProfiler.count("bir local declarations: elements in local functions", inLocalFunctions)
    }

    /**
     * The body that the IR lowering is called for and that contains [element]: the outermost one.
     */
    private fun topBodyOf(element: BirElement): BirBody? {
        var result: BirBody? = null
        var current = element.treeParent
        while (current != null) {
            if (current is BirBody) result = current
            current = current.treeParent
        }
        return result
    }

    /**
     * Whether the collecting visitor of the IR lowering visits only the children of this function.
     */
    private fun BirSimpleFunction.isHeldByReference(): Boolean =
        treeParent is BirFunctionExpression || treeParent is BirRichPropertyReference

    private fun BirClass.isLocalNotInner(): Boolean = visibility == DescriptorVisibilities.LOCAL && !isInner

    private fun <T : IrElement> BirElement.ir(): T {
        @Suppress("UNCHECKED_CAST")
        return session.irIdentityOf(this) as T
    }

    private abstract class LocalContext {
        val capturedTypeParameterToTypeParameter = LinkedHashMap<BirTypeParameter, BirTypeParameter>()
        private val irCapturedTypeParameterToTypeParameter = HashMap<IrTypeParameter, IrTypeParameter>()
        val typeRemapper = IrTypeParameterRemapper(irCapturedTypeParameterToTypeParameter)

        val ownTypeParameterMap = LinkedHashMap<BirTypeParameter, BirTypeParameter>()
        private val irOwnTypeParameterMap = HashMap<IrTypeParameter, IrTypeParameter>()
        val ownTypeParameterRemapper = IrTypeParameterRemapper(irOwnTypeParameterMap)

        fun putCapturedTypeParameters(pairs: Iterable<Pair<BirTypeParameter, BirTypeParameter>>) {
            for ([old, new] in pairs) {
                capturedTypeParameterToTypeParameter[old] = new
                irCapturedTypeParameterToTypeParameter[old.irSymbolOwner()] = new.irSymbolOwner()
            }
        }

        fun putOwnTypeParameters(pairs: Iterable<Pair<BirTypeParameter, BirTypeParameter>>) {
            for ([old, new] in pairs) {
                ownTypeParameterMap[old] = new
                irOwnTypeParameterMap[old.irSymbolOwner()] = new.irSymbolOwner()
            }
        }

        abstract val sourceFileWhenInlined: IrFileEntry?

        /**
         * The expression to get the value of [valueDeclaration], or `null` if it is read as it is.
         */
        abstract fun irGet(startOffset: Int, endOffset: Int, valueDeclaration: BirValueDeclaration): BirExpression?
    }

    private abstract class LocalContextWithClosureAsParameters(override val sourceFileWhenInlined: IrFileEntry?) : LocalContext() {
        abstract val declaration: BirFunction
        abstract val transformedDeclaration: BirFunction

        val capturedValueToParameter = HashMap<BirValueDeclaration, BirValueParameter>()

        override fun irGet(startOffset: Int, endOffset: Int, valueDeclaration: BirValueDeclaration): BirExpression? {
            val parameter = capturedValueToParameter[valueDeclaration] ?: return null
            return BirGetValueImpl(startOffset, endOffset, parameter.type, parameter.symbol)
        }
    }

    private class LocalFunctionContext(
        override val declaration: BirSimpleFunction,
        sourceFileWhenInlined: IrFileEntry?,
    ) : LocalContextWithClosureAsParameters(sourceFileWhenInlined) {
        lateinit var closure: BirClosure

        override lateinit var transformedDeclaration: BirSimpleFunction
    }

    private class LocalClassConstructorContext(
        override val declaration: BirConstructor,
        val inInlineFunctionScope: Boolean,
        sourceFileWhenInlined: IrFileEntry?,
    ) : LocalContextWithClosureAsParameters(sourceFileWhenInlined) {
        override lateinit var transformedDeclaration: BirConstructor
    }

    /**
     * The field of a captured value, which exists if something reads it.
     */
    private class PotentiallyUnusedField {
        var fieldIfUsed: BirFieldImpl? = null
            private set

        val field: BirFieldImpl
            get() = fieldIfUsed ?: BirFieldImpl().also { fieldIfUsed = it }
    }

    private inner class LocalClassContext(
        val declaration: BirClass,
        val inPublicInlineScope: Boolean,
        val constructorContext: LocalContext?,
        override val sourceFileWhenInlined: IrFileEntry?,
    ) : LocalContext() {
        lateinit var closure: BirClosure

        // The iteration order gives the order of the fields and of their initialization.
        val capturedValueToField = LinkedHashMap<BirValueDeclaration, PotentiallyUnusedField>()

        override fun irGet(startOffset: Int, endOffset: Int, valueDeclaration: BirValueDeclaration): BirExpression? {
            if (!valueDeclaration.isInlineDeclaration()) {
                // The initializers are moved to a constructor later, so they read the parameter of that constructor and not a field.
                constructorContext?.irGet(startOffset, endOffset, valueDeclaration)?.let { return it }
            }

            val field = capturedValueToField[valueDeclaration] ?: return null
            val receiver = declaration.thisReceiver!!
            return BirGetFieldImpl(
                startOffset, endOffset, field.field, valueDeclaration.type,
                receiver = BirGetValueImpl(startOffset, endOffset, receiver.type, receiver.symbol)
            )
        }

        private fun BirValueDeclaration.isInlineDeclaration(): Boolean {
            if (this !is BirValueParameter) return false
            val ir = ir<IrValueParameter>()
            return ir.parent.let { it is IrFunction && it.isInline } && ir.isInlineParameter()
        }
    }

    private class LocalClassMemberContext(val member: BirDeclaration, val classContext: LocalClassContext) : LocalContext() {
        override val sourceFileWhenInlined: IrFileEntry?
            get() = classContext.sourceFileWhenInlined

        override fun irGet(startOffset: Int, endOffset: Int, valueDeclaration: BirValueDeclaration): BirExpression? {
            val field = classContext.capturedValueToField[valueDeclaration] ?: return null
            // The accesses to an outer `this` are left as they are.
            val receiver = (if (member is BirFunction) member.dispatchReceiverParameter else classContext.declaration.thisReceiver)
                ?: error("No dispatch receiver parameter for the member")
            return BirGetFieldImpl(
                startOffset, endOffset, field.field, valueDeclaration.type,
                receiver = BirGetValueImpl(startOffset, endOffset, receiver.type, receiver.symbol)
            )
        }
    }

    private fun LocalContext.remapType(type: IrType): IrType {
        if (capturedTypeParameterToTypeParameter.isEmpty()) return type
        return typeRemapper.remapType(type)
    }

    private fun LocalContext.remapOnlyOwnTypeParameters(body: BirBody) {
        if (ownTypeParameterMap.isEmpty()) return
        body.remapTypes(ownTypeParameterRemapper)
    }

    private class ScopeData(val isInInlineFunction: Boolean, val isInPublicInlineScope: Boolean, val sourceFileWhenInlined: IrFileEntry?)

    private inner class LocalDeclarationsTransformer(val body: BirBody, val container: BirDeclaration, val file: BirFile) {
        val localFunctions = LinkedHashMap<BirFunction, LocalFunctionContext>()
        val localClasses = LinkedHashMap<BirClass, LocalClassContext>()
        val localClassConstructors = LinkedHashMap<BirConstructor, LocalClassConstructorContext>()

        private val BirFunction.transformed: BirFunction?
            get() = transformedDeclarations[this] as BirFunction?

        private val containerIsInInlineFunction: Boolean by lazy(LazyThreadSafetyMode.NONE) {
            generateSequence(container.ir<IrDeclaration>()) { it.parent as? IrDeclaration }.any { it is IrFunction && it.isInline }
        }

        private val containerIsInPublicInlineScope: Boolean by lazy(LazyThreadSafetyMode.NONE) {
            container.ir<IrDeclaration>().isInPublicInlineScope
        }

        /**
         * What the collecting visitor of the IR lowering passes to [declaration]: the properties of the nearest function
         * or inlined block around it in the body, and the file of the nearest inlined block.
         */
        private fun scopeDataOf(declaration: BirDeclaration): ScopeData {
            var flagsFound = false
            var isInInlineFunction = false
            var isInPublicInlineScope = false
            var sourceFileFound = false
            var sourceFileWhenInlined: IrFileEntry? = null
            var current = declaration.treeParent
            while (current != null && current !== body && !(flagsFound && sourceFileFound)) {
                if (current is BirInlinedFunctionBlock) {
                    if (!flagsFound) {
                        flagsFound = true
                        isInInlineFunction = current.ir<IrInlinedFunctionBlock>().isFunctionInlining()
                        isInPublicInlineScope =
                            current.inlinedFunctionSymbol?.owner?.ir<IrFunction>()?.isInPublicInlineScope ?: false
                    }
                    if (!sourceFileFound) {
                        sourceFileFound = true
                        sourceFileWhenInlined = current.inlinedFunctionFileEntry
                    }
                } else if (current is BirSimpleFunction && !flagsFound && !current.isHeldByReference()) {
                    flagsFound = true
                    isInInlineFunction = current.isInline
                    isInPublicInlineScope = current.ir<IrFunction>().isInPublicInlineScope
                }
                current = current.treeParent
            }
            return ScopeData(isInInlineFunction, isInPublicInlineScope, sourceFileWhenInlined)
        }

        fun collectFunction(declaration: BirSimpleFunction) {
            localFunctions[declaration] = LocalFunctionContext(declaration, scopeDataOf(declaration).sourceFileWhenInlined)
        }

        fun collectConstructor(declaration: BirConstructor) {
            val data = scopeDataOf(declaration)
            localClassConstructors[declaration] = LocalClassConstructorContext(
                declaration, data.isInInlineFunction || containerIsInInlineFunction, data.sourceFileWhenInlined
            )
        }

        fun collectClass(declaration: BirClass) {
            val data = scopeDataOf(declaration)
            // If there are many non-delegating constructors, each copy of the initializer requires different remapping.
            val constructorContext = declaration.declarations
                .filter { it is BirConstructor && delegationKind(it, declaration) == ConstructorDelegationKind.CALLS_SUPER }
                .mapNotNull { localClassConstructors[it] }
                .singleOrNull()
            localClasses[declaration] = LocalClassContext(
                declaration, data.isInPublicInlineScope || containerIsInPublicInlineScope, constructorContext, data.sourceFileWhenInlined
            )
        }

        fun lowerLocalDeclarations() {
            if (localFunctions.isEmpty() && localClasses.isEmpty()) return

            collectClosureForLocalDeclarations()

            transformDeclarations()

            rewriteDeclarations()
        }

        private fun collectClosureForLocalDeclarations() {
            val annotator = BirClosureAnnotator(body, container, closureBuilders, session)
            for ([declaration, context] in localFunctions) {
                context.closure = annotator.getClosure(declaration)
            }
            for ([declaration, context] in localClasses) {
                context.closure = annotator.getClosure(declaration)
            }
        }

        /**
         * `FunctionBodiesRewriter` of the IR lowering: visiting an element rewrites it in place.
         */
        private inner class Rewriter(val localContext: LocalContext?) : BirVisitor() {
            override fun visitElement(element: BirElementBase) {
                when (element) {
                    is BirClass -> {
                        if (localClasses[element] != null) return
                        if (!visitMember(element)) element.acceptChildren(this)
                    }
                    is BirConstructor -> visitConstructor(element)
                    is BirSimpleFunction -> visitFunction(element)
                    is BirAnonymousInitializer, is BirField -> {
                        element as BirDeclaration
                        if (!visitWithTheSingleConstructorContext(element) && !visitMember(element)) visitDeclaration(element)
                    }
                    is BirDeclaration -> visitDeclaration(element)
                    is BirGetValue -> visitGetValue(element)
                    is BirSetValue -> visitSetValue(element)
                    is BirCall -> visitCall(element)
                    is BirConstructorCall -> visitConstructorCall(element)
                    is BirDelegatingConstructorCall -> visitDelegatingConstructorCall(element)
                    is BirFunctionReference -> visitFunctionReference(element)
                    is BirRichFunctionReference -> visitRichFunctionReference(element)
                    is BirReturn -> visitReturn(element)
                    is BirRawFunctionReference -> {
                        element.acceptChildren(this)
                        element.symbol.owner.transformed?.let { element.symbol = it.symbol }
                    }
                    is BirDeclarationReference -> {
                        check(element.symbol.owner !in transformedDeclarations) { "Unsupported reference type for local declaration" }
                        element.acceptChildren(this)
                    }
                    else -> element.acceptChildren(this)
                }
            }

            private fun visitDeclaration(declaration: BirDeclaration) {
                check(declaration !in transformedDeclarations) { "Unsupported kind of a transformed declaration" }
                (declaration as BirElementBase).acceptChildren(this)
            }

            private fun visitFunction(declaration: BirFunction) {
                if (declaration in localFunctions) {
                    declaration.replaceWith(declaration.transformed ?: error("No transformed function for local function"))
                } else if (!visitMember(declaration)) {
                    visitDeclaration(declaration)
                }
            }

            private fun visitMember(declaration: BirDeclaration): Boolean {
                if (localContext is LocalClassContext && declaration.parent === localContext.declaration) {
                    (declaration as BirElementBase).acceptChildren(Rewriter(LocalClassMemberContext(declaration, localContext)))
                    return true
                }
                return false
            }

            private fun visitWithTheSingleConstructorContext(declaration: BirDeclaration): Boolean {
                if (localContext is LocalClassContext && declaration.parent === localContext.declaration) {
                    val constructorContext = localContext.constructorContext ?: return false
                    (declaration as BirElementBase).acceptChildren(Rewriter(constructorContext))
                    return true
                }
                return false
            }

            private fun visitConstructor(declaration: BirConstructor) {
                // The body is rewritten separately, see the loop over the constructors in rewriteDeclarations.
                val constructorContext = localClassConstructors[declaration] ?: return visitFunction(declaration)
                val transformedDeclaration = constructorContext.transformedDeclaration
                if (!headerMode) {
                    checkNotNull(declaration.body)
                }
                transformedDeclaration.body = declaration.body

                declaration.parameters.filter { it.defaultValue != null }.forEach { argument ->
                    oldParameterToNew[argument]!!.defaultValue = argument.defaultValue
                }
                declaration.replaceWith(transformedDeclaration)
            }

            private fun visitGetValue(expression: BirGetValue) {
                val declaration = expression.symbol.owner

                localContext?.irGet(expression.startOffset, expression.endOffset, declaration)?.let {
                    expression.replaceWith(it)
                    return
                }

                oldParameterToNew[declaration]?.let {
                    expression.replaceWith(BirGetValueImpl(expression.startOffset, expression.endOffset, it.type, it.symbol))
                }
            }

            private fun visitSetValue(expression: BirSetValue) {
                expression.acceptChildren(this)

                val declaration = expression.symbol.owner
                oldParameterToNew[declaration]?.let {
                    val value = expression.value
                    expression.replaceWith(BirSetValueImpl().apply {
                        initOffsets(expression.startOffset, expression.endOffset)
                        type = it.type
                        symbol = it.symbol
                        this.value = value
                        origin = expression.origin
                    })
                }
            }

            private fun visitCall(expression: BirCall) {
                expression.acceptChildren(this)

                val oldCallee = expression.symbol.owner
                val newCallee = (oldCallee.transformed ?: return) as BirSimpleFunction

                val newCall = BirCallImpl(
                    expression.startOffset, expression.endOffset,
                    expression.type,
                    newCallee.symbol,
                    typeArgumentsCount = newCallee.typeParameters.size,
                    origin = expression.origin,
                    superQualifierSymbol = expression.superQualifierSymbol
                )
                newCall.setLocalTypeArguments(oldCallee)
                newCall.copyTypeArgumentsFrom(expression, shift = newCallee.typeParameters.size - expression.typeArguments.size)
                newCall.fillArguments2(expression, newCallee)
                expression.replaceWith(newCall)
            }

            private fun visitConstructorCall(expression: BirConstructorCall) {
                expression.acceptChildren(this)

                val oldCallee = expression.symbol.owner
                val newCallee = (oldCallee.transformed ?: return) as BirConstructor

                val classTypeParametersCount = newCallee.parentAsClass.typeParameters.size
                val newCall = BirConstructorCallImpl(
                    expression.startOffset, expression.endOffset,
                    expression.type,
                    newCallee.symbol,
                    typeArgumentsCount = classTypeParametersCount + newCallee.typeParameters.size,
                    constructorTypeArgumentsCount = newCallee.typeParameters.size,
                    origin = expression.origin
                )
                var tpIndex = 0
                for (typeArgument in expression.typeArguments) {
                    newCall.typeArguments[tpIndex++] = typeArgument
                }
                newCall.fillArguments2(expression, newCallee)
                expression.replaceWith(newCall)
            }

            private fun visitDelegatingConstructorCall(expression: BirDelegatingConstructorCall) {
                expression.acceptChildren(this)

                val oldCallee = expression.symbol.owner
                val newCallee = transformedDeclarations[oldCallee] as BirConstructor? ?: return

                val newCall = BirDelegatingConstructorCallImpl(
                    expression.startOffset, expression.endOffset,
                    irBuiltIns.unitType,
                    newCallee.symbol,
                    typeArgumentsCount = expression.typeArguments.size,
                )
                newCall.fillArguments2(expression, newCallee)
                newCall.copyTypeArgumentsFrom(expression)
                expression.replaceWith(newCall)
            }

            private fun <T : BirMemberAccessExpression<*>> T.fillArguments2(oldExpression: BirMemberAccessExpression<*>, newTarget: BirFunction): T {
                val transformedNewTargetParameters = newTarget.parameters.map { newValueParameterDeclaration ->
                    val oldParameter = newParameterToOld[newValueParameterDeclaration]

                    if (oldParameter != null) {
                        oldExpression.arguments[(oldParameter.parent as BirFunction).parameters.indexOf(oldParameter)]
                    } else {
                        // The callee expects the captured value as an argument.
                        val capturedValue = newParameterToCaptured[newValueParameterDeclaration]
                            ?: throw AssertionError("Non-mapped parameter ${newValueParameterDeclaration.name}")

                        replacedCapturedValue(oldExpression.startOffset, oldExpression.endOffset, capturedValue)
                    }
                }
                arguments.clear()
                arguments.addAll(transformedNewTargetParameters)
                return this
            }

            private fun replacedCapturedValue(startOffset: Int, endOffset: Int, capturedValue: BirValueDeclaration): BirExpression {
                localContext?.irGet(startOffset, endOffset, capturedValue)?.let { return it }
                val replacement = oldParameterToNew[capturedValue] ?: capturedValue
                return BirGetValueImpl(startOffset, endOffset, replacement.type, replacement.symbol)
            }

            private fun visitFunctionReference(expression: BirFunctionReference) {
                expression.acceptChildren(this)

                val oldCallee = expression.symbol.owner
                val newCallee = oldCallee.transformed ?: return
                val newReflectionTarget = expression.reflectionTarget?.run { owner.transformed ?: owner }

                val typeParameters = if (newCallee is BirConstructor) newCallee.parentAsClass.typeParameters else newCallee.typeParameters
                val newReference = BirFunctionReferenceImpl().apply {
                    initOffsets(expression.startOffset, expression.endOffset)
                    type = expression.type
                    symbol = newCallee.symbol
                    reflectionTarget = newReflectionTarget?.symbol
                    origin = expression.origin
                    repeat(typeParameters.size) { typeArguments.add(null) }
                }
                newReference.fillArguments2(expression, newCallee)
                newReference.setLocalTypeArguments(oldCallee)
                newReference.copyTypeArgumentsFrom(expression, shift = typeParameters.size - expression.typeArguments.size)
                session.copyAttributes(newReference, expression)
                expression.replaceWith(newReference)
            }

            // Property references need no change: the lowering does not move properties.
            private fun visitRichFunctionReference(expression: BirRichFunctionReference) {
                val oldInvokeFunction = expression.invokeFunction
                expression.acceptChildren(this)
                val newReflectionTarget = expression.reflectionTargetSymbol?.run { owner.transformed ?: owner }?.symbol
                if (newReflectionTarget !== expression.reflectionTargetSymbol) expression.reflectionTargetSymbol = newReflectionTarget
                val newInvokeFunction = oldInvokeFunction.transformed as BirSimpleFunction?
                if (newInvokeFunction != null) {
                    if (expression.invokeFunction !== newInvokeFunction) expression.invokeFunction = newInvokeFunction
                    val capturedValues = newInvokeFunction.parameters.mapNotNull { newParameterToCaptured[it] }
                    val capturedValueExpressions = capturedValues.map { capturedValue ->
                        replacedCapturedValue(UNDEFINED_OFFSET, UNDEFINED_OFFSET, capturedValue)
                    }
                    expression.boundValues.addAll(0, capturedValueExpressions)
                }
            }

            private fun visitReturn(expression: BirReturn) {
                expression.acceptChildren(this)

                val oldReturnTarget = expression.returnTargetSymbol.owner as? BirFunction ?: return
                val newReturnTarget = oldReturnTarget.transformed ?: return

                expression.replaceWith(
                    BirReturnImpl(
                        expression.startOffset, expression.endOffset,
                        irBuiltIns.nothingType,
                        newReturnTarget.symbol, expression.value
                    )
                )
            }
        }

        private fun BirMemberAccessExpression<*>.copyTypeArgumentsFrom(other: BirMemberAccessExpression<*>, shift: Int = 0) {
            check(typeArguments.size == other.typeArguments.size + shift) {
                "Mismatching type arguments: ${typeArguments.size} vs ${other.typeArguments.size} + $shift"
            }
            for (i in other.typeArguments.indices) {
                typeArguments[i + shift] = other.typeArguments[i]
            }
        }

        private fun BirMemberAccessExpression<*>.setLocalTypeArguments(callee: BirFunction) {
            val context = localFunctions[callee] ?: return
            for ([outerTypeParameter, innerTypeParameter] in context.capturedTypeParameterToTypeParameter) {
                typeArguments[innerTypeParameter.index] = outerTypeParameter.irSymbolOwner().defaultType
            }
        }

        private fun rewriteFunctionBody(declaration: BirElement, localContext: LocalContext?) {
            (declaration as BirElementBase).acceptChildren(Rewriter(localContext))
        }

        private fun rewriteClassMembers(irClass: BirClass, localClassContext: LocalClassContext) {
            val constructors = irClass.declarations.filterIsInstance<BirConstructor>()

            (irClass as BirElementBase).acceptChildren(Rewriter(localClassContext))

            // The bodies of the constructors belong to the transformed constructors now.
            val constructorsByDelegationKinds: Map<ConstructorDelegationKind, List<LocalClassConstructorContext>> = constructors
                .map { localClassConstructors[it]!! }
                .groupBy { delegationKind(it.transformedDeclaration, irClass) }

            val constructorsCallingSuper = constructorsByDelegationKinds[ConstructorDelegationKind.CALLS_SUPER].orEmpty()

            if (constructorsCallingSuper.isEmpty() && constructorsByDelegationKinds[ConstructorDelegationKind.PARTIAL_LINKAGE_ERROR] == null) {
                check(irClass.origin.isSynthetic) { "Expected at least one constructor calling super" }
                return
            }

            val usedCaptureFields = createFieldsForCapturedValues(localClassContext)
            irClass.declarations += usedCaptureFields

            val ir = irClass.ir<IrClass>()
            ir.capturedFields = (ir.capturedFields ?: emptyList()) + usedCaptureFields.map { it.ir<IrField>() }

            for (constructorContext in constructorsCallingSuper) {
                val blockBody = constructorContext.transformedDeclaration.body as? BirBlockBody
                    ?: throw AssertionError("Unexpected constructor body")

                // The fields are set in the order of the arguments: `AnonymousObjectTransformer` relies on it.
                blockBody.statements.addAll(
                    0,
                    localClassContext.capturedValueToField.mapNotNull { [capturedValue, field] ->
                        val symbol = field.fieldIfUsed ?: return@mapNotNull null
                        val receiver = irClass.thisReceiver!!
                        BirSetFieldImpl(
                            UNDEFINED_OFFSET, UNDEFINED_OFFSET, symbol,
                            BirGetValueImpl(UNDEFINED_OFFSET, UNDEFINED_OFFSET, receiver.type, receiver.symbol),
                            constructorContext.irGet(UNDEFINED_OFFSET, UNDEFINED_OFFSET, capturedValue)!!,
                            irBuiltIns.unitType,
                            IrStatementOrigin.STATEMENT_ORIGIN_INITIALIZER_OF_FIELD_FOR_CAPTURED_VALUE
                        )
                    }
                )
            }
        }

        private fun rewriteDeclarations() {
            localFunctions.values.forEach {
                // The body and the default values belong to the transformed function already.
                rewriteFunctionBody(it.transformedDeclaration, it)
            }

            localClassConstructors.values.forEach { constructorContext ->
                rewriteFunctionBody(constructorContext.declaration, constructorContext)

                if (!constructorContext.declaration.isPrimary) return@forEach

                (constructorContext.declaration.parent as BirClass).declarations
                    .filterIsInstance<BirAnonymousInitializer>()
                    .forEach { rewriteFunctionBody(it, constructorContext) }
            }

            localClasses.values.forEach {
                rewriteClassMembers(it.declaration, it)
            }

            rewriteFunctionBody(body, null)
        }

        private fun transformDeclarations() {
            localFunctions.values.forEach {
                createTransformedSimpleFunction(it)
            }

            if (!cleanedUp) {
                cleanedUp = true
                cleanUpLocalFunctionsForUnboundSymbols()
            }

            localClasses.values.forEach {
                val ir = it.declaration.ir<IrClass>()
                ir.isOriginallyLocalDeclaration = true
                val visibility = JvmVisibilityPolicy.forClass(ir, it.inPublicInlineScope)
                if (visibility != it.declaration.visibility) it.declaration.visibility = visibility
                irLowering.processLocalClass(ir, it.inPublicInlineScope)
                it.closure.capturedValues.associateWithTo(it.capturedValueToField) { PotentiallyUnusedField() }
                ir.sourceFileWhenInlined = it.sourceFileWhenInlined
            }

            localClassConstructors.values.forEach {
                createTransformedConstructorDeclaration(it)
            }
        }

        /**
         * Removes the functions that `Fir2IrDeclarationStorage.fillUnboundSymbols()` creates, which duplicate the lifted local functions.
         */
        private fun cleanUpLocalFunctionsForUnboundSymbols() {
            val fileClass = file.declarations.singleOrNull { it is BirClass && it.ir<IrClass>().isFacadeClass } as? BirClass ?: return
            fileClass.declarations.removeAll { declaration ->
                declaration is BirFunction && declaration.origin == IrDeclarationOrigin.FILLED_FOR_UNBOUND_SYMBOL
                        && declaration.visibility == DescriptorVisibilities.LOCAL
            }
        }

        private fun createTransformedSimpleFunction(localFunctionContext: LocalFunctionContext) {
            val oldDeclaration = localFunctionContext.declaration
            if (oldDeclaration.dispatchReceiverParameter != null) {
                throw AssertionError("local functions must not have dispatch receiver")
            }
            val irOldDeclaration = oldDeclaration.ir<IrSimpleFunction>()

            val capturedValues = localFunctionContext.closure.capturedValues
            val capturedTypeParameters = localFunctionContext.closure.capturedTypeParameters

            val newDeclaration = newBirFunction(
                oldDeclaration.startOffset, oldDeclaration.endOffset, oldDeclaration.origin, oldDeclaration.name, oldDeclaration.returnType
            ).apply {
                updateFrom(oldDeclaration)
                name = irLowering.nameOfLiftedFunction(irOldDeclaration)
                visibility = JvmVisibilityPolicy.forSimpleFunction(irOldDeclaration)
                modality = Modality.FINAL
            }

            localFunctionContext.transformedDeclaration = newDeclaration

            // An inline lambda is not moved out of its scope, so the type parameters it uses stay available to it.
            val newTypeParameters =
                if (oldDeclaration.origin == IrDeclarationOrigin.INLINE_LAMBDA) emptyList()
                else newDeclaration.copyTypeParameters(capturedTypeParameters)
            localFunctionContext.putCapturedTypeParameters(capturedTypeParameters.zip(newTypeParameters))
            newDeclaration.copyTypeParametersFrom(oldDeclaration, parameterMap = localFunctionContext.capturedTypeParameterToTypeParameter)
            val ownTypeParameters = oldDeclaration.typeParameters.zip(newDeclaration.typeParameters.drop(newTypeParameters.size))
            localFunctionContext.putOwnTypeParameters(ownTypeParameters)
            localFunctionContext.putCapturedTypeParameters(ownTypeParameters)
            // The type parameters of the old declaration may depend on the captured type parameters.
            newDeclaration.typeParameters.drop(newTypeParameters.size).forEach { tp ->
                tp.superTypes = tp.superTypes.map { localFunctionContext.remapType(it) }
            }

            newDeclaration.parent = oldDeclaration.parent
            newDeclaration.returnType = localFunctionContext.remapType(oldDeclaration.returnType)
            session.copyAttributes(newDeclaration, oldDeclaration)
            val irNewDeclaration = newDeclaration.ir<IrSimpleFunction>()
            irNewDeclaration.isOriginallyLocalDeclaration = true

            newDeclaration.parameters = createTransformedValueParameters(
                capturedValues, localFunctionContext, oldDeclaration, newDeclaration,
                isExplicitLocalFunction = oldDeclaration.origin == IrDeclarationOrigin.LOCAL_FUNCTION
            )
            newDeclaration.recordTransformedValueParameters(localFunctionContext)

            newDeclaration.annotations = oldDeclaration.annotations
            irNewDeclaration.sourceFileWhenInlined = localFunctionContext.sourceFileWhenInlined
            irNewDeclaration.customNameInReflection = oldDeclaration.name

            newDeclaration.body = oldDeclaration.body
            newDeclaration.body?.let { localFunctionContext.remapOnlyOwnTypeParameters(it) }

            for (argument in oldDeclaration.parameters) {
                val body = argument.defaultValue ?: continue
                localFunctionContext.remapOnlyOwnTypeParameters(body)
                oldParameterToNew[argument]!!.defaultValue = body
            }

            transformedDeclarations[oldDeclaration] = newDeclaration
        }

        private fun createTransformedValueParameters(
            capturedValues: List<BirValueDeclaration>,
            localFunctionContext: LocalContext,
            oldDeclaration: BirFunction,
            newDeclaration: BirFunction,
            isExplicitLocalFunction: Boolean = false,
        ): List<BirValueParameter> {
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

            val irOldDeclaration = oldDeclaration.ir<IrDeclaration>()
            val generatedNames = mutableSetOf<String>()
            val parametersForCapturedValues = capturedValues.map { p ->
                val irCapturedValue = p.ir<IrValueDeclaration>()
                BirValueParameterImpl().apply {
                    // A local declaration may have been inlined from another file, so there are no offsets in this file for it.
                    initOffsets(UNDEFINED_OFFSET, UNDEFINED_OFFSET)
                    markFilled()
                    origin =
                        if (p is BirValueParameter &&
                            p.kind in listOf(IrParameterKind.DispatchReceiver, IrParameterKind.ExtensionReceiver) &&
                            newDeclaration is BirConstructor
                        ) BOUND_RECEIVER_PARAMETER
                        else BOUND_VALUE_PARAMETER
                    name = irLowering.suggestNameForCapturedValue(
                        irCapturedValue, generatedNames, isExplicitLocalFunction = isExplicitLocalFunction,
                        baseName = irLowering.capturedValueBaseName(irCapturedValue, irOldDeclaration)
                    )
                    kind = IrParameterKind.Regular
                    type = localFunctionContext.remapType(p.type)
                    isCrossinline = (p as? BirValueParameter)?.isCrossinline == true
                    isNoinline = (p as? BirValueParameter)?.isNoinline == true
                }.also {
                    newParameterToCaptured[it] = p
                }
            }

            // The captured values go before the regular parameters, which keeps the canonical order of the parameter kinds.
            val capturedValuesStartIndex = transformedParameters.indexOfFirst { it.kind == IrParameterKind.Regular }
                .takeIf { it != -1 } ?: transformedParameters.size
            return buildList {
                addAll(transformedParameters)
                addAll(capturedValuesStartIndex, parametersForCapturedValues)
            }
        }

        private fun BirFunction.recordTransformedValueParameters(localContext: LocalContextWithClosureAsParameters) {
            parameters.forEach {
                val capturedValue = newParameterToCaptured[it]
                if (capturedValue != null) {
                    localContext.capturedValueToParameter[capturedValue] = it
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
            val irOldDeclaration = oldDeclaration.ir<IrConstructor>()

            val localClassContext = localClasses[oldDeclaration.parent]!!
            val capturedValues = localClassContext.closure.capturedValues

            // A constructor that was transformed before gets its context back.
            irOldDeclaration.capturedConstructor?.let { irNewDeclaration ->
                val newDeclaration = irNewDeclaration.bir<BirConstructor>()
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

            val newDeclaration = newBirConstructor(oldDeclaration.origin, oldDeclaration.returnType).apply {
                updateFrom(oldDeclaration)
                visibility = JvmVisibilityPolicy.forConstructor(irOldDeclaration, constructorContext.inInlineFunctionScope)
            }

            constructorContext.transformedDeclaration = newDeclaration

            newDeclaration.parent = localClassContext.declaration
            newDeclaration.copyTypeParametersFrom(oldDeclaration)

            oldDeclaration.parameters
                .firstOrNull { it.kind == IrParameterKind.DispatchReceiver || it.kind == IrParameterKind.ExtensionReceiver }
                ?.run { throw AssertionError("Local class constructor can't have $kind") }

            newDeclaration.parameters = createTransformedValueParameters(capturedValues, localClassContext, oldDeclaration, newDeclaration)
            newDeclaration.recordTransformedValueParameters(constructorContext)

            newDeclaration.annotations = oldDeclaration.annotations

            newDeclaration.metadata = oldDeclaration.metadata

            transformedDeclarations[oldDeclaration] = newDeclaration
            irOldDeclaration.capturedConstructor = newDeclaration.ir()
        }

        private fun createFieldsForCapturedValues(localClassContext: LocalClassContext): List<BirField> {
            val classDeclaration = localClassContext.declaration
            val irClassDeclaration = classDeclaration.ir<IrClass>()
            val generatedNames = mutableSetOf<String>()
            return localClassContext.capturedValueToField.mapNotNull { [capturedValue, field] ->
                val newField = field.fieldIfUsed ?: return@mapNotNull null
                val irCapturedValue = capturedValue.ir<IrValueDeclaration>()
                newField.apply {
                    initOffsets(classDeclaration.startOffset, classDeclaration.endOffset)
                    markFilled()
                    origin = if (capturedValue is BirValueParameter && capturedValue.isCrossinline)
                        LocalDeclarationsLowering.DECLARATION_ORIGIN_FIELD_FOR_CROSSINLINE_CAPTURED_VALUE
                    else
                        LocalDeclarationsLowering.DECLARATION_ORIGIN_FIELD_FOR_CAPTURED_VALUE
                    name = irLowering.suggestNameForCapturedValue(
                        irCapturedValue, generatedNames, baseName = irLowering.capturedValueBaseName(irCapturedValue, irClassDeclaration)
                    )
                    visibility = JvmVisibilityPolicy.forCapturedField(irCapturedValue.symbol)
                    type = capturedValue.type
                    isFinal = true
                    isStatic = false
                    isExternal = false
                }
            }
        }

        private fun <K, V> MutableMap<K, V>.putAbsentOrSame(key: K, value: V) {
            val current = this.getOrPut(key) { value }

            if (current != value) {
                error("$current != $value")
            }
        }
    }

    /**
     * `IrConstructor.delegationKind` for [constructor] of [constructedClass].
     */
    private fun delegationKind(constructor: BirConstructor, constructedClass: BirClass): ConstructorDelegationKind {
        val superClass = constructedClass.superTypes
            .mapNotNull { it as? IrSimpleType }
            .firstOrNull { (it.classifier.owner as IrClass).run { kind == ClassKind.CLASS || kind == ClassKind.ENUM_CLASS } }
            ?: irBuiltIns.anyType
        val irConstructedClass = session.irIdentityOf(constructedClass) as IrClass
        var callsSuper = false
        var numberOfDelegatingCalls = 0
        var hasPartialLinkageError = false
        (constructor as BirElementBase).acceptChildren(object : BirVisitor() {
            override fun visitElement(element: BirElementBase) {
                when (element) {
                    // Nested classes are skipped.
                    is BirClass -> return
                    is BirDelegatingConstructorCall -> {
                        numberOfDelegatingCalls++
                        val delegatingClass = (session.irIdentityOf(element.symbol.owner.parent) as IrClass)
                        if (delegatingClass.symbol == superClass.classifierOrFail)
                            callsSuper = true
                        else if (delegatingClass.symbol != irConstructedClass.symbol)
                            throw AssertionError(
                                "Expected either call to another constructor of the class being constructed or" +
                                        " call to super class constructor. But was: $delegatingClass with '${delegatingClass.name}' name"
                            )
                    }
                    is BirExpression -> hasPartialLinkageError = hasPartialLinkageError || element.isPartialLinkageRuntimeError()
                    else -> {}
                }
                element.acceptChildren(this)
            }
        })

        val delegationKind: ConstructorDelegationKind? = when (numberOfDelegatingCalls) {
            0 -> if (hasPartialLinkageError || headerMode) ConstructorDelegationKind.PARTIAL_LINKAGE_ERROR else null
            1 -> if (callsSuper) ConstructorDelegationKind.CALLS_SUPER else ConstructorDelegationKind.CALLS_THIS
            else -> null
        }

        return delegationKind
            ?: throw AssertionError("Expected exactly one delegating constructor call but $numberOfDelegatingCalls encountered")
    }

    private fun BirStatement.isPartialLinkageRuntimeError(): Boolean = when (this) {
        is BirCall -> origin == IrStatementOrigin.PARTIAL_LINKAGE_RUNTIME_ERROR
        is BirContainerExpression ->
            origin == IrStatementOrigin.PARTIAL_LINKAGE_RUNTIME_ERROR || statements.any { it.isPartialLinkageRuntimeError() }
        else -> false
    }
}

/**
 * `IrElement.remapTypes`: applies [typeRemapper] to every type in the subtree.
 */
internal fun BirElement.remapTypes(typeRemapper: TypeRemapper) {
    fun remap(type: IrType): IrType = typeRemapper.remapType(type)
    val visitor = object : BirVisitor() {
        override fun visitElement(element: BirElementBase) {
            when (element) {
                is BirValueParameter -> {
                    element.varargElementType?.let { old -> remap(old).let { if (it !== old) element.varargElementType = it } }
                    element.type.let { old -> remap(old).let { if (it !== old) element.type = it } }
                }
                is BirClass -> {
                    element.valueClassRepresentation?.let { element.valueClassRepresentation = it.mapUnderlyingType { type -> remap(type) as IrSimpleType } }
                    element.superTypes = element.superTypes.map(::remap)
                }
                is BirTypeParameter -> element.superTypes = element.superTypes.map(::remap)
                is BirFunction -> element.returnType.let { old -> remap(old).let { if (it !== old) element.returnType = it } }
                is BirField -> element.type.let { old -> remap(old).let { if (it !== old) element.type = it } }
                is BirLocalDelegatedProperty -> element.type.let { old -> remap(old).let { if (it !== old) element.type = it } }
                is BirTypeAlias -> element.expandedType.let { old -> remap(old).let { if (it !== old) element.expandedType = it } }
                is BirVariable -> element.type.let { old -> remap(old).let { if (it !== old) element.type = it } }
                is BirExpression -> {
                    element.type.let { old -> remap(old).let { if (it !== old) element.type = it } }
                    when (element) {
                        is BirMemberAccessExpression<*> -> remapList(element.typeArguments)
                        is BirClassReference -> element.classType.let { old -> remap(old).let { if (it !== old) element.classType = it } }
                        is BirConstantObject -> {
                            val arguments = element.typeArguments
                            for (i in arguments.indices) {
                                val old = arguments[i]
                                val new = remap(old)
                                if (new !== old) arguments[i] = new
                            }
                        }
                        is BirTypeOperatorCall ->
                            element.typeOperand.let { old -> remap(old).let { if (it !== old) element.typeOperand = it } }
                        is BirVararg ->
                            element.varargElementType.let { old -> remap(old).let { if (it !== old) element.varargElementType = it } }
                        else -> {}
                    }
                }
                else -> {}
            }
            element.acceptChildren(this)
        }

        private fun remapList(arguments: MutableList<IrType?>) {
            for (i in arguments.indices) {
                val old = arguments[i] ?: continue
                val new = remap(old)
                if (new !== old) arguments[i] = new
            }
        }
    }
    visitor.visitElement(this as BirElementBase)
}
