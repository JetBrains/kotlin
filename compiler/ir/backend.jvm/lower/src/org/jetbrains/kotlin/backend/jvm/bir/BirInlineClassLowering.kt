/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.bir

import org.jetbrains.kotlin.backend.common.lower.createIrBuilder
import org.jetbrains.kotlin.backend.common.lower.irBlockBody
import org.jetbrains.kotlin.backend.common.phaser.LoweringProfiler
import org.jetbrains.kotlin.backend.jvm.*
import org.jetbrains.kotlin.backend.jvm.JvmLoweredDeclarationOrigin.INLINE_CLASS_CONSTRUCTOR_SYNTHETIC_PARAMETER
import org.jetbrains.kotlin.backend.jvm.ir.*
import org.jetbrains.kotlin.backend.jvm.lower.JvmInlineClassLowering
import org.jetbrains.kotlin.backend.jvm.lower.needsDummySignature
import org.jetbrains.kotlin.bir.*
import org.jetbrains.kotlin.codegen.state.unboxInlineClass
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.UNDEFINED_OFFSET
import org.jetbrains.kotlin.ir.builders.*
import org.jetbrains.kotlin.ir.builders.declarations.addValueParameter
import org.jetbrains.kotlin.ir.builders.declarations.buildConstructor
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.IrAnnotationImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.fromSymbolOwner
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.ir.util.isNullable
import org.jetbrains.kotlin.name.JvmStandardClassIds
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.resolve.JVM_INLINE_ANNOTATION_FQ_NAME

/**
 * `JvmInlineClassLowering` on BIR.
 *
 * The IR lowering is one transformer that keeps state between its visits: the replacement functions it has asked for, which are shared
 * with the lowerings of other files, and the values it redirects. So the elements it does something for are taken from the index
 * and visited in the order of the tree, with the part of a visit that precedes the children in [enter] and the rest in [exit].
 *
 * The decisions read the signatures of IR declarations, as the IR lowering does, and so do the caches of replacement functions.
 * A replacement function comes from them as an IR function without a body; the bodies and the default values it takes over
 * are moved on BIR. A function that is built from signatures only is built as IR by the code of the IR lowering and converted.
 */
internal class BirInlineClassLowering(context: BirJvmContext) : BirLoweringPhase(context) {
    override val replaces: String get() = "JvmInlineClassLowering"

    private val irContext = context.irContext
    private val irBuiltIns = context.irBuiltIns
    private val irLowering = JvmInlineClassLowering(irContext)
    private val replacements: MemoizedInlineClassReplacements get() = irContext.inlineClassReplacements

    private val visited: BirIndexKey<BirElement> = BirIndexKey<BirElement>(
        replaces,
        listOf(
            BirClass::class.java, BirFunction::class.java, BirAnonymousInitializer::class.java, BirFunctionAccessExpression::class.java,
            BirGetField::class.java, BirValueAccessExpression::class.java, BirVariable::class.java, BirReturn::class.java,
            BirRawFunctionReference::class.java, BirRichFunctionReference::class.java,
        ),
        // Only parameters are redirected: the parameters of a replaced function and the receiver of an inline class.
        predicate = { it !is BirValueAccessExpression || it.symbol.owner is BirValueParameter },
    ).also { context.keys += it }

    private val valueMap = HashMap<BirValueDeclaration, BirValueDeclaration>()

    /**
     * The bodies whose statements the IR lowering visits one by one, so that a function among them is visited as any other
     * declaration and not as a member.
     */
    private val bodiesWithPlainStatements = HashSet<BirBody>()

    /** What [enter] decided for every element that is being visited, for [exit]. */
    private val decisions = ArrayList<Any>()

    private object Plain
    private object FieldGetterCall
    private object EqualsCall
    private object InlineClassFieldAccess
    private class CallReplacement(val replacement: BirSimpleFunction, val type: IrType)
    private class FlatFunction(val irFunction: IrFunction)
    private class ReplacedFunction(val irFunction: IrFunction, val replacement: BirSimpleFunction, val thisVar: BirVariable?)

    override fun lower(file: BirFile) {
        valueMap.clear()
        decisions.clear()
        bodiesWithPlainStatements.clear()
        if (countsElements) countElements(file)
        session.traverseInTreeOrder(visited, ::enter, ::exit)
    }

    private val countsElements = LoweringProfiler.enabled && System.getProperty("kotlin.bir.stats") == "true"

    /**
     * Counts the elements of the file and those of them that are visited, to compare with the IR lowering, which visits every element.
     */
    private fun countElements(file: BirFile) {
        var all = 0L
        object : BirVisitor() {
            override fun visitElement(element: BirElementBase) {
                all++
                element.acceptChildren(this)
            }
        }.visitElement(file)
        LoweringProfiler.count("bir inline classes: elements of the file", all)
        LoweringProfiler.count("bir inline classes: elements taken from the index", session.toList(visited).size.toLong())
    }

    /**
     * Visits the elements of the subtree of [root] the way [lower] visits the elements of the file.
     */
    private fun transform(root: BirElement) {
        session.traverseSubtreeInTreeOrder(visited, root, ::enter, ::exit)
    }

    private fun <T : IrElement> BirElement.ir(): T {
        @Suppress("UNCHECKED_CAST")
        return session.irOf(this) as T
    }

    private fun <T : IrElement> BirElement.irIdentity(): T {
        @Suppress("UNCHECKED_CAST")
        return session.irIdentityOf(this) as T
    }

    private fun bir(function: IrSimpleFunction): BirSimpleFunction = session.importSignature(function) as BirSimpleFunction

    private fun replacementOf(function: BirFunction, irFunction: IrFunction): BirSimpleFunction? {
        val replacement = replacements.getReplacementFunction(irFunction) ?: return null
        // The replacement takes the metadata of the function.
        if (!(function as BirElementBase).isExternalView && function.metadata !== irFunction.metadata) function.metadata = irFunction.metadata
        check(replacement is IrSimpleFunction) { "A replacement is expected to be a simple function" }
        return bir(replacement)
    }

    private fun setAnnotations(declaration: BirDeclaration, annotations: List<IrAnnotation>) {
        declaration.annotations = annotations
        declaration.irIdentity<IrDeclaration>().annotations = annotations
    }

    private fun addBindingsFor(original: BirFunction, replacement: BirFunction) {
        for ([param, newParam] in original.parameters.zip(replacement.parameters)) {
            valueMap[param] = newParam
        }
    }

    private fun enter(element: BirElement): Boolean {
        when (element) {
            is BirClass -> {
                // The arguments to the primary constructor are in scope in the initializers of the fields.
                element.primaryConstructor?.let { constructor ->
                    replacementOf(constructor, constructor.ir())?.let { replacement -> addBindingsFor(constructor, replacement) }
                }
                decisions.add(Plain)
                return true
            }
            is BirFunction -> return enterFunction(element)
            is BirAnonymousInitializer -> {
                // The anonymous initializers of an inline class are processed when its primary constructor is built.
                if ((element.parent as? BirClass)?.irIdentity<IrClass>()?.isInlineClass == true && !element.isStatic) return false
                decisions.add(Plain)
                return true
            }
            is BirCall -> {
                val irCallee = element.symbol.owner.ir<IrSimpleFunction>()
                when {
                    irCallee.isInlineClassFieldGetter -> decisions.add(FieldGetterCall)
                    element.isEqEqCallOnInlineClass(irCallee) || element.isEqualsMethodCallOnInlineClass(irCallee) -> decisions.add(EqualsCall)
                    else -> enterFunctionAccess(element, irCallee)
                }
                return true
            }
            is BirFunctionAccessExpression -> {
                enterFunctionAccess(element, element.symbol.owner.ir())
                return true
            }
            is BirGetField -> {
                decisions.add(if (element.symbol.owner.ir<IrField>().isInlineClassField) InlineClassFieldAccess else Plain)
                return true
            }
            is BirGetValue -> {
                valueMap[element.symbol.owner]?.let {
                    element.replaceWith(BirGetValueImpl(element.startOffset, element.endOffset, it.type, it.symbol, element.origin))
                }
                return false
            }
            is BirSetValue -> {
                decisions.add(valueMap[element.symbol.owner] ?: Plain)
                return true
            }
            is BirRichFunctionReference -> {
                // An inline lambda has no replacement, but its slots hold the underlying values. Its bound values keep their names.
                encodeInlineClassIntoNames(element.invokeFunction.parameters.drop(element.boundValues.size))
                decisions.add(Plain)
                return true
            }
            is BirVariable -> {
                // Temporaries do not go in the local variable table, so their names are left as they are.
                if (element.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && element.origin != IrDeclarationOrigin.FOR_LOOP_ITERATOR) {
                    val irVariable = element.ir<IrVariable>()
                    replacements.encodeInlineClassIntoName(irVariable)
                    if (element.name != irVariable.name) element.name = irVariable.name
                }
                decisions.add(Plain)
                return true
            }
            is BirReturn -> {
                val target = element.returnTargetSymbol.owner
                if (target is BirFunction) {
                    val irTarget = target.ir<IrFunction>()
                    val suffix = with(irLowering) { irTarget.hashSuffix() }
                    if (suffix == null || !irTarget.name.asString().endsWith(suffix)) {
                        replacementOf(target, irTarget)?.let { element.returnTargetSymbol = it.symbol }
                    }
                }
                decisions.add(Plain)
                return true
            }
            is BirRawFunctionReference -> {
                if (!element.irIdentity<IrRawFunctionReference>().needsDummySignature) {
                    val function = element.symbol.owner
                    replacementOf(function, function.ir())?.let { element.symbol = it.symbol }
                }
                return false
            }
            else -> error("Unexpected element")
        }
    }

    private fun exit(element: BirElement) {
        val decision = decisions.removeLast()
        if (decision === Plain) {
            if (element is BirClass) exitClass(element)
            return
        }
        when (decision) {
            is FlatFunction -> exitFunctionWithoutReplacement(element as BirFunction, decision.irFunction)
            is ReplacedFunction -> exitReplacedFunction(element as BirFunction, decision)
            is CallReplacement -> exitFunctionAccess(element as BirFunctionAccessExpression, decision)
            FieldGetterCall -> {
                // Getting the underlying field of an inline class merely changes the IR type: the representations are the same.
                element as BirCall
                val arg = element.dispatchReceiver!!
                val from = element.symbol.owner.ir<IrSimpleFunction>().dispatchReceiverParameter!!.type
                val to = replacements.getUnboxFunction(from.erasedUpperBound).returnType
                element.replaceWith(unsafeCoerceToUnboxed(arg, from, to))
            }
            EqualsCall -> {
                element as BirCall
                specializeEqualsCall(element, left = element.arguments[0]!!, right = element.arguments[1]!!)?.let { element.replaceWith(it) }
            }
            InlineClassFieldAccess -> {
                element as BirGetField
                val receiver = element.receiver!!
                // The field of a nullable variable is read after a null check, so the type is not null.
                element.replaceWith(unsafeCoerceToUnboxed(receiver, receiver.type.makeNotNull(), element.symbol.owner.type))
            }
            is BirValueDeclaration -> {
                element as BirSetValue
                val value = element.value
                element.replaceWith(BirSetValueImpl().apply {
                    initOffsets(element.startOffset, element.endOffset)
                    type = decision.type
                    symbol = decision.symbol
                    this.value = value
                    origin = element.origin
                })
            }
            else -> error("Unexpected decision")
        }
    }

    // ---- Classes

    private fun exitClass(declaration: BirClass) {
        val irClass = declaration.ir<IrClass>()
        if (irClass.isInlineClass) {
            handleSpecificNewClass(declaration, irClass)
        }

        // @JvmExposeBoxed is generated only on callables, so it is dropped from classes.
        val annotations = declaration.annotations.withoutJvmExposeBoxedAnnotation()
        if (annotations.size != declaration.annotations.size) setAnnotations(declaration, annotations)
    }

    private fun handleSpecificNewClass(declaration: BirClass, irClass: IrClass) {
        val constructor = declaration.primaryConstructor!!
        // The field getter is used by reflection and cannot be removed here unless it is internal.
        declaration.declarations.removeAll {
            it === constructor ||
                    (it is BirFunction && it.irIdentity<IrFunction>().isInlineClassFieldGetter && !it.visibility.isPublicAPI)
        }
        buildPrimaryInlineClassConstructor(declaration, constructor)
        addExposedForJavaSecondaryConstructors(declaration)
        buildBoxFunction(declaration)
        buildUnboxFunction(declaration)
        buildSpecializedEqualsMethodIfNeeded(declaration)
        // The JvmInline annotation.
        if (!irClass.hasAnnotation(JVM_INLINE_ANNOTATION_FQ_NAME)) {
            val annotationConstructor = irContext.symbols.jvmInlineAnnotation.constructors.first()
            setAnnotations(
                declaration,
                declaration.annotations + IrAnnotationImpl.fromSymbolOwner(annotationConstructor.owner.returnType, annotationConstructor)
            )
        }
    }

    /**
     * Converts a member that the code of the IR lowering built for [irClass] as a whole and adds it to [declaration].
     */
    private fun addBuiltMember(declaration: BirClass, member: IrDeclaration) {
        declaration.declarations += session.importIr(member) as BirDeclaration
    }

    private fun buildPrimaryInlineClassConstructor(valueClass: BirClass, constructor: BirConstructor) {
        val irValueClass = valueClass.ir<IrClass>()
        val irConstructor = constructor.irIdentity<IrConstructor>()
        // The default primary constructor, built from the signature of the old one.
        val irPrimaryConstructor = irValueClass.factory.buildConstructor {
            updateFrom(irConstructor)
            visibility = DescriptorVisibilities.PRIVATE
            origin = JvmLoweredDeclarationOrigin.SYNTHETIC_INLINE_CLASS_MEMBER
        }.apply {
            parent = irValueClass
            copyFunctionSignatureFrom(irConstructor)
            // Don't create a default argument stub for the primary constructor
            parameters.forEach { it.defaultValue = null }
            if (irConstructor.shouldBeExposedByAnnotationOrFlag(irContext)) {
                addValueParameter {
                    origin = INLINE_CLASS_CONSTRUCTOR_SYNTHETIC_PARAMETER
                    name = Name.identifier($$"$nonExposedMarker")
                    type = irContext.symbols.boxingConstructorMarkerClass.defaultType
                }
            }
            // Only exposed declarations should be annotated with @JvmExposeBoxed in bytecode
            annotations = irConstructor.annotations.withoutJvmExposeBoxedAnnotation()
            // A Valhalla value class has a strict backing field (JEP 401), which must be assigned before super().
            val fieldInitBeforeSuper = irValueClass.isKotlinValhallaValueClass(irContext.config.languageVersionSettings)
            body = irContext.createIrBuilder(this.symbol).irBlockBody(this) {
                val superCall = irDelegatingConstructorCall(context.irBuiltIns.anyClass.owner.constructors.single())
                val fieldInit = irSetField(
                    irGet(irValueClass.thisReceiver!!),
                    getInlineClassBackingField(irValueClass),
                    irGet(this@apply.parameters[0])
                )
                if (fieldInitBeforeSuper) {
                    +fieldInit
                    +superCall
                } else {
                    +superCall
                    +fieldInit
                }
            }
        }
        addBuiltMember(valueClass, irPrimaryConstructor)
        val irNewValueClass = valueClass.ir<IrClass>()

        // The static bridge method to the primary constructor, with null checks, default arguments and anonymous initializers.
        val irFunction = replacements.getReplacementFunction(irConstructor)
        require(irFunction is IrSimpleFunction) { "Expected the primary constructor to be replaced by a simple function" }
        val function = bir(irFunction)

        val initBlocks = valueClass.declarations.filterIsInstance<BirAnonymousInitializer>().filterNot { it.isStatic }

        // The default values of the old constructor belong to the replacement.
        for ([oldParameter, parameter] in constructor.parameters.zip(function.parameters)) {
            val defaultValue = oldParameter.defaultValue ?: continue
            parameter.defaultValue = defaultValue
            transform(defaultValue)
        }
        val body = BirBlockBodyImpl(UNDEFINED_OFFSET, UNDEFINED_OFFSET)
        bodiesWithPlainStatements.add(body)
        // The first and the last statement, built as the IR lowering builds them.
        val irBody = irContext.createIrBuilder(irFunction.symbol).irBlockBody {
            val argument = irFunction.parameters[0]
            val thisValue = irTemporary(unsafeCoerceFromUnboxedIr(irGet(argument), argument.type, irFunction.returnType))
            +irReturn(irGet(thisValue))
        }
        val thisValue = session.importIr(irBody.statements[0]) as BirVariable
        body.statements.add(thisValue)
        valueMap[valueClass.thisReceiver!!] = thisValue
        for (initBlock in initBlocks) {
            for (statement in initBlock.body.statements.toList()) {
                body.statements.add(statement)
                transform(statement)
            }
        }
        body.statements.add(session.importIr(irBody.statements[1]) as BirStatement)
        function.body = body

        valueClass.declarations.removeAll(initBlocks)
        valueClass.declarations += function

        if (irConstructor.shouldBeExposedByAnnotationOrFlag(irContext)) {
            addExposedForJavaConstructor(valueClass, irNewValueClass, irConstructor, irPrimaryConstructor, irFunction)
        }
    }

    private fun addExposedForJavaConstructor(
        valueClass: BirClass,
        irValueClass: IrClass,
        irConstructor: IrConstructor,
        primaryConstructor: IrConstructor,
        function: IrSimpleFunction,
    ) {
        val exposed = irValueClass.factory.buildConstructor {
            updateFrom(irConstructor)
            isPrimary = false
            origin = JvmLoweredDeclarationOrigin.EXPOSED_INLINE_CLASS_CONSTRUCTOR
        }.apply {
            parent = irValueClass
            // Don't create a default argument stub for the exposed constructor
            copyFunctionSignatureFrom(irConstructor)
            parameters.forEach { it.defaultValue = null }
            annotations = irConstructor.annotations.withJvmExposeBoxedAnnotation(irConstructor, irContext)
            body = irContext.createIrBuilder(symbol).irBlockBody(this) {
                // Call private constructor
                +irDelegatingConstructorCall(primaryConstructor).apply {
                    passTypeArgumentsFrom(primaryConstructor)
                    arguments[0] = irGet(parameters[0])
                    arguments[1] = irNull()
                }
                // Call constructor-impl to run init blocks
                +irCall(function).apply {
                    arguments[0] = irGet(parameters[0])
                    passTypeArgumentsFrom(primaryConstructor)
                }
            }
        }
        addBuiltMember(valueClass, exposed)

        // The no-arg constructor for usage by something like Hibernate. It reads the default value through `constructor-impl$default`.
        val defaultValue = irConstructor.parameters.singleOrNull()?.defaultValue
        if (defaultValue != null) {
            val noArg = irValueClass.factory.buildConstructor {
                updateFrom(irConstructor)
                isPrimary = false
                origin = JvmLoweredDeclarationOrigin.EXPOSED_INLINE_CLASS_CONSTRUCTOR
                returnType = irConstructor.returnType
            }.apply {
                parent = irValueClass
                copyTypeParametersFrom(irConstructor)
                annotations = irConstructor.annotations.withJvmExposeBoxedAnnotation(irConstructor, irContext)
                body = irContext.createIrBuilder(symbol).irBlockBody(this) {
                    val tmp = with(irLowering) {
                        irUnderlyingValueFromConstructorImpl(function, primaryConstructor) {
                            arguments[0] = null
                            passTypeArgumentsFrom(primaryConstructor)
                        }
                    }
                    +irDelegatingConstructorCall(primaryConstructor).apply {
                        passTypeArgumentsFrom(primaryConstructor)
                        arguments[0] = irGet(tmp)
                        arguments[1] = irNull()
                    }
                }
            }
            addBuiltMember(valueClass, noArg)
        }
    }

    private fun addExposedForJavaSecondaryConstructors(valueClass: BirClass) {
        val irValueClass = valueClass.ir<IrClass>()
        val primaryConstructor = irValueClass.primaryConstructor!!

        val exposedSecondaryConstructors = irValueClass.declarations.filterIsInstance<IrSimpleFunction>()
            .filter { it.origin == JvmLoweredDeclarationOrigin.STATIC_INLINE_CLASS_CONSTRUCTOR }
            .mapNotNull { ctor ->
                val constructor = ctor.originalFunctionOfStaticInlineClassReplacement as? IrConstructor ?: return@mapNotNull null
                if (constructor.isPrimary || !constructor.shouldBeExposedByAnnotationOrFlag(irContext)) return@mapNotNull null
                constructor to ctor
            }

        for ([constructor, replacement] in exposedSecondaryConstructors) {
            addBuiltMember(
                valueClass,
                with(irLowering) { irValueClass.buildExposedForJavaSecondaryConstructor(constructor, primaryConstructor, replacement, false) }
            )
            if (with(irLowering) { constructor.hasUnsignedVararg }) {
                addBuiltMember(
                    valueClass,
                    with(irLowering) { valueClass.ir<IrClass>().buildExposedForJavaSecondaryConstructor(constructor, primaryConstructor, replacement, true) }
                )
            }
        }
    }

    private fun buildBoxFunction(valueClass: BirClass) {
        val irValueClass = valueClass.ir<IrClass>()
        val irFunction = replacements.getBoxFunction(irValueClass)
        val function = bir(irFunction)
        val irBody = with(irContext.createIrBuilder(irFunction.symbol)) {
            irExprBody(
                irCall(irValueClass.primaryConstructor!!.symbol).apply {
                    passTypeArgumentsFrom(irFunction)
                    arguments[0] = irGet(irFunction.parameters[0])
                    if (with(irLowering) { irValueClass.hasNonExposedPrimaryConstructorWithMarker }) {
                        arguments[1] = irNull()
                    }
                }
            )
        }
        function.body = session.importIr(irBody) as BirBody
        valueClass.declarations += function
    }

    private fun buildUnboxFunction(valueClass: BirClass) {
        val irValueClass = valueClass.ir<IrClass>()
        val irFunction = replacements.getUnboxFunction(irValueClass)
        val function = bir(irFunction)
        val field = getInlineClassBackingField(irValueClass)

        val irBody = irContext.createIrBuilder(irFunction.symbol).irBlockBody {
            val thisVal = irGet(irFunction.dispatchReceiverParameter!!)
            +irReturn(irGetField(thisVal, field))
        }
        function.body = session.importIr(irBody) as BirBody
        valueClass.declarations += function
    }

    private fun buildSpecializedEqualsMethodIfNeeded(valueClass: BirClass) {
        val irValueClass = valueClass.ir<IrClass>()
        val irFunction = replacements.getSpecializedEqualsMethod(irValueClass, irBuiltIns)
        val function = bir(irFunction)
        // The specialized equals may be the static replacement of a typed equals, which has a body then.
        if (function.body != null) return
        val irBody = with(irLowering) { buildSpecializedEqualsBody(irValueClass, irFunction) }
        function.body = session.importIr(irBody) as BirBody
        valueClass.declarations += function
    }

    // ---- Functions

    private fun enterFunction(function: BirFunction): Boolean {
        val parent = function.treeParent
        if (parent !is BirClass && parent !is BirStatementContainer || parent in bodiesWithPlainStatements) {
            decisions.add(Plain)
            return true
        }
        val irFunction = function.ir<IrFunction>()
        if (irFunction is IrConstructor && irFunction.isPrimary && irFunction.constructedClass.isInlineClass) {
            return false
        }

        val replacement = replacementOf(function, irFunction)
        if (replacement == null) {
            decisions.add(FlatFunction(irFunction))
            return true
        }
        if (irFunction is IrSimpleFunction && irFunction.overriddenSymbols.any { it.owner.parentAsClass.isFun }) {
            // If fun interface methods are already mangled, do not mangle them twice.
            val suffix = with(irLowering) { irFunction.hashSuffix() }
            if (suffix != null && irFunction.name.asString().endsWith(suffix)) {
                decisions.add(Plain)
                return true
            }
        }

        addBindingsFor(function, replacement)
        // The default values belong to the replacement, where they are visited before the body.
        for ([parameter, newParameter] in function.parameters.zip(replacement.parameters)) {
            val defaultValue = parameter.defaultValue ?: continue
            newParameter.defaultValue = defaultValue
            transform(defaultValue)
        }
        if (function is BirConstructor) {
            // A secondary constructor of an inline class becomes a static function that returns the unboxed value.
            val irReplacement = replacement.irIdentity<IrSimpleFunction>()
            lateinit var irThisVar: IrVariable
            irContext.createIrBuilder(irReplacement.symbol, irReplacement.startOffset, irReplacement.endOffset).irBlockBody(irReplacement) {
                irThisVar = irTemporary(irType = irReplacement.returnType, nameHint = "\$this")
            }
            val thisVar = session.importIr(irThisVar) as BirVariable
            valueMap[(function.parent as BirClass).thisReceiver!!] = thisVar
            (function.body as? BirBlockBody)?.let {
                bodiesWithPlainStatements.add(it)
                prepareSecondaryConstructorBody(it, function, thisVar, replacement)
            }
            decisions.add(ReplacedFunction(irFunction, replacement, thisVar))
        } else {
            decisions.add(ReplacedFunction(irFunction, replacement, null))
        }
        return true
    }

    /**
     * Makes the statements of the body of a secondary [constructor] of an inline class assign and return the unboxed value [thisVar]:
     * the first pass of the IR lowering over them. Nested classes are left alone.
     */
    private fun prepareSecondaryConstructorBody(body: BirBlockBody, constructor: BirFunction, thisVar: BirVariable, replacement: BirSimpleFunction) {
        val delegatingCalls = ArrayList<BirDelegatingConstructorCall>()
        val returns = ArrayList<BirReturn>()
        val visitor = object : BirVisitor() {
            override fun visitElement(element: BirElementBase) {
                if (element is BirClass) return
                element.acceptChildren(this)
                when (element) {
                    is BirDelegatingConstructorCall -> delegatingCalls.add(element)
                    is BirReturn -> if (element.returnTargetSymbol === constructor.symbol) returns.add(element)
                    else -> {}
                }
            }
        }
        for (statement in body.statements) visitor.visitElement(statement as BirElementBase)
        val start = replacement.startOffset
        val end = replacement.endOffset
        for (call in delegatingCalls) {
            // The result of the delegating constructor call is the value: `this` is not used before the call.
            val set = BirSetValueImpl()
            set.initOffsets(start, end)
            set.type = irBuiltIns.unitType
            set.symbol = thisVar.symbol
            set.origin = IrStatementOrigin.EQ
            call.replaceWith(set)
            set.value = call
        }
        for (expression in returns) {
            // The returned expression may have side effects, so it is evaluated before the value is returned.
            val value = expression.value
            val block = BirBlockImpl(expression.startOffset, expression.endOffset, thisVar.type)
            val newReturn = BirReturnImpl(start, end, irBuiltIns.nothingType, replacement.symbol, block)
            expression.replaceWith(newReturn)
            block.statements.add(value)
            block.statements.add(BirGetValueImpl(expression.startOffset, expression.endOffset, thisVar.type, thisVar.symbol))
        }
    }

    private fun exitFunctionWithoutReplacement(function: BirFunction, irFunction: IrFunction) {
        if (irFunction is IrConstructor && irFunction.constructedClass.modality == Modality.SEALED) {
            // A sealed class constructor is never exposed - sealed class cannot be instantiated by itself.
            val annotations = function.annotations.withoutJvmExposeBoxedAnnotation()
            if (annotations.size != function.annotations.size) setAnnotations(function, annotations)
        }

        if (irFunction is IrConstructor && with(irLowering) { irFunction.shouldBeExposed() }) {
            if (irFunction.parameters.filter { it.type.isInlineClassType() }.all { it.type.isBoxedInlineClassType() }) {
                // The constructor is exposed already, so only the annotation is propagated to it.
                setAnnotations(function, function.annotations.withJvmExposeBoxedAnnotation(irFunction, irContext))
                if (irFunction.constructedClass.isKotlinValhallaValueClass(irContext.config.languageVersionSettings)) {
                    unboxFieldValuesBeforeAssignments(function as BirConstructor)
                }
                return
            }

            val exposed = listOfNotNull(
                with(irLowering) { createOrdinaryClassExposedConstructor(irFunction, false) },
                if (with(irLowering) { irFunction.hasUnsignedVararg }) with(irLowering) { createOrdinaryClassExposedConstructor(irFunction, true) } else null,
            ).map { session.importIr(it) as BirDeclaration }
            setAnnotations(function, function.annotations.withoutJvmExposeBoxedAnnotation())
            // The exposed constructors take boxed values, so they keep the source names
            encodeInlineClassIntoParameterNames(function, irFunction)
            insertAfter(function, exposed)
            return
        }

        // A function that is not mangled can override a mangled one, so the overridden symbols are brought up to date.
        if (function is BirSimpleFunction) {
            val overridden = replacements.replaceOverriddenSymbols(irFunction as IrSimpleFunction)
            val current = function.overriddenSymbols
            if (overridden.size != current.size || overridden.indices.any { current[it].owner.irIdentity<IrSimpleFunction>().symbol != overridden[it] }) {
                function.overriddenSymbols = overridden.map { session.birOf(it.owner) as BirSimpleFunction }
            }
        }
        encodeInlineClassIntoParameterNames(function, irFunction)
    }

    private fun insertAfter(declaration: BirDeclaration, added: List<BirDeclaration>) {
        if (added.isEmpty()) return
        @Suppress("UNCHECKED_CAST")
        val list = when (val parent = declaration.treeParent) {
            is BirClass -> parent.declarations as MutableList<BirElement>
            is BirStatementContainer -> parent.statements as MutableList<BirElement>
            else -> error("Unexpected parent of a function")
        }
        list.addAll(list.indexOf(declaration) + 1, added)
    }

    private fun encodeInlineClassIntoParameterNames(function: BirFunction, irFunction: IrFunction) {
        replacements.encodeInlineClassIntoParameterNames(irFunction)
        copyNames(function.parameters, irFunction.parameters)
    }

    private fun encodeInlineClassIntoNames(parameters: List<BirValueParameter>) {
        if (parameters.isEmpty()) return
        val irParameters = parameters.map { it.ir<IrValueParameter>() }
        replacements.encodeInlineClassIntoNames(irParameters)
        copyNames(parameters, irParameters)
    }

    private fun copyNames(parameters: List<BirValueParameter>, irParameters: List<IrValueParameter>) {
        for ([parameter, irParameter] in parameters.zip(irParameters)) {
            if (parameter.name != irParameter.name) parameter.name = irParameter.name
        }
    }

    private fun exitReplacedFunction(function: BirFunction, decision: ReplacedFunction) {
        val replacement = decision.replacement
        val irFunction = decision.irFunction
        val irReplacement = replacement.irIdentity<IrSimpleFunction>()
        if (function is BirConstructor) {
            // The statements of the constructor, which assign the value, and the return of the value.
            val thisVar = decision.thisVar!!
            val start = replacement.startOffset
            val end = replacement.endOffset
            val body = BirBlockBodyImpl(start, end)
            body.statements.add(thisVar)
            (function.body as? BirBlockBody)?.let { body.statements.addAll(it.statements.toList()) }
            body.statements.add(
                BirReturnImpl(start, end, irBuiltIns.nothingType, replacement.symbol, BirGetValueImpl(start, end, thisVar.type, thisVar.symbol))
            )
            replacement.body = body
            function.replaceWith(replacement)
            return
        }

        replacement.body = function.body
        session.copyAttributes(replacement, function)

        irFunction as IrSimpleFunction
        val exposed = irFunction.shouldBeExposedByAnnotationOrFlag(irContext)
        // Don't create a wrapper for functions which are only used in an unboxed context
        if (!(exposed && !irFunction.isFakeOverride) &&
            (irFunction.overriddenSymbols.isEmpty() || irReplacement.dispatchReceiverParameter != null || irFunction.isStatic)
        ) {
            function.replaceWith(replacement)
            return
        } else if (exposed && with(irLowering) { irFunction.acceptsNullableResultWithoutRenaming() }) {
            // Propagate @JvmExposeBoxed annotation
            setAnnotations(replacement, replacement.annotations.withJvmExposeBoxedAnnotation(irReplacement, irContext))
            function.replaceWith(replacement)
            return
        }

        val syncedReplacement = replacement.ir<IrSimpleFunction>()
        val bridgeFunction = createBridgeFunction(function, irFunction, replacement, syncedReplacement, false)
        val irBridgeFunction = bridgeFunction.irIdentity<IrSimpleFunction>()
        val boxedVarargBridgeFunction = if (
            with(irLowering) { irFunction.hasUnsignedVararg } &&
            irBridgeFunction.hasAnnotation(JvmStandardClassIds.JVM_EXPOSE_BOXED_ANNOTATION_FQ_NAME) &&
            !(irBridgeFunction.isFakeOverride && irBridgeFunction.parentAsClass.isInlineClass)
        ) {
            createBridgeFunction(function, irFunction, replacement, syncedReplacement, true).apply {
                // A new overload, which overrides nothing
                overriddenSymbols = emptyList()
            }
        } else null
        // Non-exposed counterparts should lack @JvmExposeBoxed.
        setAnnotations(function, function.annotations.withoutJvmExposeBoxedAnnotation())

        function.replaceWith(replacement)
        insertAfter(replacement, listOfNotNull(bridgeFunction, boxedVarargBridgeFunction))
    }

    /**
     * The bridge that the IR lowering builds for [function] from signatures, with the copies of the default values of [function],
     * which are in [replacement] and are copied on BIR.
     */
    private fun createBridgeFunction(
        function: BirFunction,
        irFunction: IrSimpleFunction,
        replacement: BirSimpleFunction,
        irReplacement: IrSimpleFunction,
        boxedVararg: Boolean,
    ): BirSimpleFunction {
        val replacementBodyBefore = irReplacement.body
        val irBridge = with(irLowering) { createBridgeFunction(irFunction, irReplacement, boxedVararg) }
        val bridge = bir(irBridge)
        bridge.body = irBridge.body?.let { session.importIr(it) as BirBody }
        if (irReplacement.body !== replacementBodyBefore) {
            // The bridge is a fake override that the replacement calls.
            replacement.body = session.importIr(irReplacement.body!!) as BirBody
        }
        val parameterMapping = function.parameters.zip(bridge.parameters).toMap()
        for ([index, parameter] in function.parameters.withIndex()) {
            // The default value of the parameter is in the replacement.
            val defaultValue = replacement.parameters[index].defaultValue ?: continue
            bridge.parameters[index].defaultValue = parameter.copyDefaultValue(defaultValue, bridge, valueParametersMapping = parameterMapping)
        }
        return bridge
    }

    // ---- Expressions

    private fun enterFunctionAccess(expression: BirFunctionAccessExpression, irFunction: IrFunction) {
        val replacement = replacementOf(expression.symbol.owner, irFunction)
        if (replacement == null) {
            decisions.add(Plain)
            return
        }
        decisions.add(CallReplacement(replacement, irFunction.returnType.substitute(expression.typeSubstitutionMap(irFunction))))
    }

    private fun exitFunctionAccess(expression: BirFunctionAccessExpression, decision: CallReplacement) {
        val replacement = decision.replacement
        val newCall = BirCallImpl(
            expression.startOffset, expression.endOffset, decision.type, replacement.symbol,
            typeArgumentsCount = replacement.typeParameters.size,
            origin = expression.origin,
            superQualifierSymbol = (expression as? BirCall)?.superQualifierSymbol,
        )
        check(newCall.typeArguments.size == expression.typeArguments.size) { "Mismatching type arguments" }
        for (i in expression.typeArguments.indices) {
            newCall.typeArguments[i] = expression.typeArguments[i]
        }
        val arguments = expression.arguments.toList()
        newCall.arguments.clear()
        newCall.arguments.addAll(arguments)
        expression.replaceWith(newCall)
    }

    private fun BirFunctionAccessExpression.typeSubstitutionMap(irFunction: IrFunction): Map<IrTypeParameterSymbol, IrType> {
        val typeParameters = irFunction.allTypeParameters

        val superQualifierSymbol = (this as? BirCall)?.superQualifierSymbol
        val hasDispatchReceiver = this is BirCall && irFunction.dispatchReceiverParameter != null

        val receiverType = when {
            superQualifierSymbol != null -> superQualifierSymbol.owner.irIdentity<IrClass>().defaultType
            hasDispatchReceiver -> arguments[0]?.type as? IrSimpleType
            else -> null
        }

        val dispatchReceiverTypeArguments = receiverType?.arguments ?: emptyList()

        if (typeParameters.isEmpty() && dispatchReceiverTypeArguments.isEmpty()) {
            return emptyMap()
        }

        val result = mutableMapOf<IrTypeParameterSymbol, IrType>()
        if (dispatchReceiverTypeArguments.isNotEmpty()) {
            val parentTypeParameters =
                when (irFunction) {
                    is IrConstructor -> {
                        val constructedClass = irFunction.parentAsClass
                        if (!constructedClass.isInner && arguments[0] != null) {
                            throw AssertionError("Non-inner class constructor reference with dispatch receiver")
                        }
                        extractTypeParameters(constructedClass.parent as IrClass)
                    }
                    is IrSimpleFunction -> {
                        extractTypeParameters(irFunction.parentClassOrNull!!)
                    }
                }
            for ([index, typeParam] in parentTypeParameters.withIndex()) {
                dispatchReceiverTypeArguments[index].typeOrNull?.let {
                    result[typeParam.symbol] = it
                }
            }
        }
        return typeParameters.withIndex().associateTo(result) {
            it.value.symbol to this.typeArguments[it.index]!!
        }
    }

    private fun coerce(intrinsic: org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol, to: IrType): BirCall =
        BirCallImpl(UNDEFINED_OFFSET, UNDEFINED_OFFSET, to, context.bir(intrinsic))

    private fun unsafeCoerceFromUnboxedIr(argument: IrExpression, from: IrType, to: IrType): IrExpression =
        IrCallImpl.fromSymbolOwner(UNDEFINED_OFFSET, UNDEFINED_OFFSET, to, irContext.symbols.unsafeCoerceFromUnboxedIntrinsic).apply {
            typeArguments[0] = from
            typeArguments[1] = to
            arguments[0] = argument
        }

    private fun unsafeCoerceToUnboxed(argument: BirExpression, from: IrType, to: IrType): BirExpression =
        coerce(irContext.symbols.unsafeCoerceToUnboxedIntrinsic, to).apply {
            val underlyingType = from.erasedUpperBound.inlineClassRepresentation?.underlyingType
            if (underlyingType?.isTypeParameter() == true) {
                typeArguments[0] = from
                typeArguments[1] = underlyingType
                arguments[0] = BirTypeOperatorCallImpl(
                    UNDEFINED_OFFSET, UNDEFINED_OFFSET, to, IrTypeOperator.IMPLICIT_CAST, underlyingType, argument
                )
            } else {
                typeArguments[0] = from
                typeArguments[1] = to
                arguments[0] = argument
            }
        }

    private fun BirExpression.coerceToUnboxed(): BirExpression = unsafeCoerceToUnboxed(this, this.type, this.type.unboxInlineClass())

    private fun BirCall.isEqualsMethodCallOnInlineClass(irCallee: IrSimpleFunction): Boolean {
        if (!irCallee.isEquals()) return false
        val receiverClass = dispatchReceiver?.type?.classOrNull?.owner
        return receiverClass != null && with(irLowering) { receiverClass.canUseSpecializedEqMethod }
    }

    private fun BirCall.isEqEqCallOnInlineClass(irCallee: IrSimpleFunction): Boolean {
        // Reference equality is not allowed on values of inline class type, so it is enough to check for eqeq.
        if (irCallee.symbol != irBuiltIns.eqeqSymbol) return false
        val leftOperandClass = arguments[0]?.type?.classOrNull?.owner ?: return false
        return with(irLowering) { leftOperandClass.canUseSpecializedEqMethod }
    }

    // Precondition: left has an inline class type, but may not be unboxed
    private fun specializeEqualsCall(expression: BirCall, left: BirExpression, right: BirExpression): BirExpression? {
        // There's already special handling for null-comparisons in the Equals intrinsic.
        if (left.isNullConst() || right.isNullConst())
            return null

        // We don't specialize calls when both arguments are boxed.
        val leftIsUnboxed = left.type.unboxInlineClass() != left.type
        val rightIsUnboxed = right.type.unboxInlineClass() != right.type
        if (!leftIsUnboxed && !rightIsUnboxed)
            return null

        // A generic inline class field getter may produce a type parameter type, for which equals can't be specialized.
        if (left.type.classOrNull == null)
            return null

        val builder = context.builder(expression)

        // Precondition: left is an unboxed inline class type
        fun equals(left: BirExpression, right: BirExpression): BirExpression {
            // Unsigned types use primitive comparisons
            if (left.type.isUnsigned() && right.type.isUnsigned() && rightIsUnboxed)
                return builder.irEquals(left.coerceToUnboxed(), right.coerceToUnboxed())

            val leftOperandClass = left.type.classOrNull!!.owner
            val equalsMethod = if (rightIsUnboxed && leftOperandClass == right.type.classOrNull!!.owner) {
                replacements.getSpecializedEqualsMethod(leftOperandClass, irBuiltIns)
            } else {
                session.syncHeaders()
                val equals = leftOperandClass.functions.single { it.name.asString() == "equals" && it.overriddenSymbols.isNotEmpty() }
                replacements.getReplacementFunction(equals)!! as IrSimpleFunction
            }

            return builder.irCall(bir(equalsMethod)).apply {
                arguments.clear()
                arguments.add(left)
                arguments.add(right)
            }
        }

        val leftNullCheck = left.type.isNullable()
        val rightNullCheck = rightIsUnboxed && right.type.isNullable() // equals-impl has a nullable second argument
        return if (leftNullCheck || rightNullCheck) {
            builder.irBlock {
                val leftVal = if (left is BirGetValue) left.symbol.owner else temporary(builder, left).also { +it }
                val rightVal = if (right is BirGetValue) right.symbol.owner else temporary(builder, right).also { +it }

                val equalsCall = equals(
                    if (leftNullCheck) builder.irImplicitCast(builder.irGet(leftVal), left.type.makeNotNull()) else builder.irGet(leftVal),
                    if (rightNullCheck) builder.irImplicitCast(builder.irGet(rightVal), right.type.makeNotNull()) else builder.irGet(rightVal)
                )

                val equalsRight = if (rightNullCheck) {
                    builder.irIfNull(irBuiltIns.booleanType, builder.irGet(rightVal), builder.irBoolean(false), equalsCall)
                } else {
                    equalsCall
                }

                if (leftNullCheck) {
                    +builder.irIfNull(irBuiltIns.booleanType, builder.irGet(leftVal), builder.irEqualsNull(builder.irGet(rightVal)), equalsRight)
                } else {
                    +equalsRight
                }
            }
        } else {
            equals(left, right)
        }
    }

    private fun BirExpression.isNullConst(): Boolean = this is BirConst && kind == IrConstKind.Null

    /**
     * `irTemporary`: a temporary variable with the offsets of [builder].
     */
    private fun temporary(builder: BirBuilder, value: BirExpression): BirVariable =
        BirVariableImpl(
            builder.startOffset, builder.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE,
            Name.identifier(builder.inventNameForTemporary()), value.type, isVar = false,
        ).apply { initializer = value }

    // The strict fields of a Valhalla value class are assigned before super(), where no branch may follow an assignment.
    // Unboxing a boxed inline class value checks it for null, so the field values and the super constructor arguments
    // are unboxed beforehand. An explicit cast keeps the unboxing in the temporary.
    private fun unboxFieldValuesBeforeAssignments(constructor: BirConstructor) {
        val statements = (constructor.body as? BirBlockBody)?.statements ?: return
        val superCallIndex = statements.indexOfFirst { it is BirDelegatingConstructorCall }
        if (superCallIndex < 0) return
        val superCall = statements[superCallIndex] as BirDelegatingConstructorCall
        val builder = context.builder(UNDEFINED_OFFSET, UNDEFINED_OFFSET)
        fun BirExpression.unboxedInto(type: IrType, nameHint: String): BirVariable {
            val start = startOffset
            val end = endOffset
            return builder.createTemporaryVariable(
                BirTypeOperatorCallImpl(start, end, type, IrTypeOperator.IMPLICIT_CAST, type, this), nameHint = nameHint,
            )
        }

        val temporaries = mutableListOf<BirVariable>()
        val fieldAssignments = statements.subList(0, superCallIndex).filterIsInstance<BirSetField>()
        for (setField in fieldAssignments) {
            val value = setField.value.takeIf { it.type.isInlineClassType() } ?: continue
            val start = value.startOffset
            val end = value.endOffset
            val temporary = value.unboxedInto(setField.symbol.owner.type, "fieldValue")
            temporaries += temporary
            setField.value = BirGetValueImpl(start, end, temporary.type, temporary.symbol)
        }
        val parameters = superCall.symbol.owner.ir<IrFunction>().parameters
        for (index in superCall.arguments.indices) {
            val argument = superCall.arguments[index]?.takeIf { it.type.isInlineClassType() } ?: continue
            val start = argument.startOffset
            val end = argument.endOffset
            val temporary = argument.unboxedInto(parameters[index].type.eraseTypeParameters(), "superArgument")
            temporaries += temporary
            superCall.arguments[index] = BirGetValueImpl(start, end, temporary.type, temporary.symbol)
        }
        val firstAssignmentIndex = fieldAssignments.firstOrNull()?.let(statements::indexOf) ?: superCallIndex
        statements.addAll(firstAssignmentIndex, temporaries)
    }
}
