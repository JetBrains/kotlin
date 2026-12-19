/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.bir

import org.jetbrains.kotlin.backend.common.lower.DeclarationIrBuilder
import org.jetbrains.kotlin.backend.common.lower.createIrBuilder
import org.jetbrains.kotlin.backend.common.lower.irNot
import org.jetbrains.kotlin.backend.jvm.JvmLoweredDeclarationOrigin
import org.jetbrains.kotlin.backend.jvm.JvmLoweredStatementOrigin
import org.jetbrains.kotlin.backend.jvm.ir.getJvmVisibilityOfDefaultArgumentStub
import org.jetbrains.kotlin.backend.jvm.lower.JvmDefaultArgumentFunctionFactory
import org.jetbrains.kotlin.bir.*
import org.jetbrains.kotlin.ir.UNDEFINED_OFFSET
import org.jetbrains.kotlin.ir.builders.*
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.name.JvmStandardClassIds
import org.jetbrains.kotlin.utils.addToStdlib.assignFrom

/**
 * `JvmDefaultArgumentStubGenerator` on BIR. The members of the classes from the index are visited in the order of the IR lowering.
 *
 * The stub of a function is created by the factory of the IR lowering, which reads the signatures of the function and of
 * the functions it overrides in all files, and shares the stubs with the lowerings of all files. The stub comes as
 * an IR function without a body and is converted to BIR. Its body is built on BIR, because it takes over the default value
 * expressions of the function.
 */
internal class BirDefaultArgumentStubGenerator(context: BirJvmContext) : BirLoweringPhase(context) {
    override val replaces: String get() = "JvmDefaultArgumentStubGenerator"

    private val classes = key<BirClass>()
    private val irContext = context.irContext
    private val irBuiltIns = context.irBuiltIns
    private val factory = JvmDefaultArgumentFunctionFactory(irContext)

    override fun lower(file: BirFile) {
        session.traverseInTreeOrder(classes, enter = { true }, exit = { transformMembers(it.declarations) })
        transformMembers(file.declarations)
    }

    private fun transformMembers(declarations: MutableList<BirDeclaration>) {
        var index = 0
        while (index < declarations.size) {
            val declaration = declarations[index]
            check(declaration !is BirProperty) { "Properties are expected to be lowered" }
            val stub = if (declaration is BirFunction) lower(declaration) else null
            if (stub != null) {
                declarations.add(index + 1, stub)
                index += 2
            } else {
                index++
            }
        }
    }

    private fun lower(function: BirFunction): BirFunction? {
        val irFunction = context.ir(function)
        if (irFunction !is IrConstructor && irFunction.hasAnnotation(JvmStandardClassIds.JVM_EXPOSE_BOXED_ANNOTATION_FQ_NAME)) return null
        val irStub = factory.generateDefaultsFunction(
            irFunction,
            skipInlineMethods = false,
            skipExternalMethods = false,
            forceSetOverrideSymbols = true,
            irFunction.getJvmVisibilityOfDefaultArgumentStub(),
            useConstructorMarker = irFunction is IrConstructor || irFunction.origin == JvmLoweredDeclarationOrigin.STATIC_INLINE_CLASS_CONSTRUCTOR,
            irFunction.copyAnnotations(),
        ) ?: return null
        val stub = irStub.bir<BirFunction>()
        if (!(stub is BirSimpleFunction && stub.isFakeOverride)) {
            stub.body = generateDefaultStubBody(stub, irStub, function, irFunction)
        }
        return stub
    }

    private fun generateDefaultStubBody(stub: BirFunction, irStub: IrFunction, original: BirFunction, irOriginal: IrFunction): BirBody {
        val builder = irContext.createIrBuilder(irStub.symbol, irStub.startOffset, irStub.endOffset)
        val startOffset = stub.startOffset
        val endOffset = stub.endOffset
        val body = BirBlockBodyImpl(UNDEFINED_OFFSET, UNDEFINED_OFFSET)

        // In order to deal with forward references in default value lambdas, accesses to the parameter before it has been
        // determined if there is a default value or not is redirected to the actual parameter of the $default function.
        val variables = HashMap<BirValueDeclaration, BirValueDeclaration>()
        original.parameters.forEachIndexed { index, parameter ->
            variables[parameter] = stub.parameters[index]
        }

        superCallHandlerCheck(builder, irOriginal, irStub)?.let { body.statements.add(session.importIr(it) as BirStatement) }

        val intAnd = irBuiltIns.intAndSymbol
        var defaultableParameterIndex = -1
        val variablesForDefaultParameters = original.parameters.mapIndexed { index, valueParameter ->
            val canHaveDefaultValue = valueParameter.canHaveDefaultValue()
            if (canHaveDefaultValue) {
                defaultableParameterIndex++
            }
            val parameter = stub.parameters[index]
            val remapped = valueParameter.defaultValue?.let { defaultValue ->
                require(canHaveDefaultValue) { "Parameter ${valueParameter.name} cannot have a default value" }
                val irMask = irStub.parameters[original.parameters.size + defaultableParameterIndex / 32]
                val condition = builder.run {
                    val mask = irGet(irMask)
                    val bit = irInt(1 shl (defaultableParameterIndex % 32))
                    irNotEquals(irCallOp(intAnd, context.irBuiltIns.intType, mask, bit), irInt(0))
                }
                val expression = remapValues(defaultValue.expression, variables)
                // The JVM inliner expects exactly this code: an if-then without an else that sets the parameter.
                val set = BirSetValueImpl().apply {
                    initOffsets(startOffset, endOffset)
                    type = irBuiltIns.unitType
                    symbol = parameter.symbol
                    value = expression
                    origin = IrStatementOrigin.EQ
                }
                body.statements.add(
                    BirWhenImpl(startOffset, endOffset, irBuiltIns.unitType).apply {
                        branches.add(BirBranchImpl(condition.startOffset, set.endOffset, session.importIr(condition) as BirExpression, set))
                    }
                )
                parameter
            }
            variables[valueParameter] = remapped ?: parameter
            remapped
        }

        val irVariables = variablesForDefaultParameters.map { it?.let { variable -> (variable as BirElementBase).sourceIr as IrValueParameter } }
        val last = builder.run {
            when (irOriginal) {
                is IrConstructor -> irDelegatingConstructorCall(irOriginal).apply {
                    passTypeArgumentsFrom(irStub.parentAsClass)
                    passTypeArgumentsFrom(irStub, offset = irStub.parentAsClass.typeParameters.size)
                    arguments.assignFrom(irVariables zip irStub.parameters) { irGet(it.first ?: it.second) }
                }
                is IrSimpleFunction -> irReturn(dispatchToImplementation(irOriginal, irStub, irVariables))
            }
        }
        body.statements.add(session.importIr(last) as BirStatement)
        return body
    }

    /**
     * Redirects the accesses to the values in [variables] inside [root], which becomes a part of the stub.
     * A root that is such an access itself stays where it is, and a new access is returned.
     */
    private fun remapValues(root: BirExpression, variables: Map<BirValueDeclaration, BirValueDeclaration>): BirExpression {
        val visitor = object : BirVisitor() {
            override fun visitElement(element: BirElementBase) {
                element.acceptChildren(this)
                when (element) {
                    is BirGetValue -> variables[element.symbol.owner]?.let {
                        element.type = it.type
                        element.symbol = it.symbol
                    }
                    is BirSetValue -> variables[element.symbol.owner]?.let { element.symbol = it.symbol }
                    else -> {}
                }
            }
        }
        when (root) {
            is BirGetValue -> {
                val newValue = variables[root.symbol.owner] ?: return root
                return BirGetValueImpl(root.startOffset, root.endOffset, newValue.type, newValue.symbol, root.origin)
            }
            is BirSetValue -> {
                (root as BirElementBase).acceptChildren(visitor)
                val newValue = variables[root.symbol.owner] ?: return root
                return BirSetValueImpl().apply {
                    initOffsets(root.startOffset, root.endOffset)
                    type = root.type
                    symbol = newValue.symbol
                    value = root.value
                    origin = root.origin
                }
            }
            else -> {
                visitor.visitElement(root as BirElementBase)
                return root
            }
        }
    }

    private fun superCallHandlerCheck(builder: DeclarationIrBuilder, irFunction: IrFunction, newIrFunction: IrFunction): IrExpression? {
        if (irFunction !is IrSimpleFunction
            || !irContext.shouldGenerateHandlerParameterForDefaultBodyFun
            || irFunction.isTopLevelDeclaration
            || (irFunction.parent as? IrClass)?.isFinalClass == true
        )
            return null

        val handlerDeclaration = newIrFunction.parameters.last()
        return builder.run {
            irIfThen(
                context.irBuiltIns.unitType,
                irNot(irEqualsNull(irGet(handlerDeclaration))),
                irCall(irContext.symbols.throwUnsupportedOperationException).apply {
                    arguments[0] = irString(
                        "Super calls with default arguments not supported in this target, function: ${irFunction.name.asString()}"
                    )
                }
            )
        }
    }

    private fun DeclarationIrBuilder.dispatchToImplementation(
        irFunction: IrSimpleFunction,
        newIrFunction: IrFunction,
        variablesForDefaultParameters: List<IrValueDeclaration?>,
    ): IrExpression =
        // Since the call to the underlying implementation in a default stub has different inlining behavior we need to mark it.
        irCall(irFunction, origin = JvmLoweredStatementOrigin.DEFAULT_STUB_CALL_TO_IMPLEMENTATION).apply {
            passTypeArgumentsFrom(newIrFunction)
            symbol.owner.parameters.forEachIndexed { index, parameter ->
                val variable = variablesForDefaultParameters[index]
                if (variable == null) {
                    arguments[index] = irGet(newIrFunction.parameters[index])
                } else {
                    val paramType = parameter.type
                    // The JVM backend doesn't introduce new variables, and hence may have incompatible types here.
                    val value = if (!paramType.isNullable() && variable.type.isNullable()) {
                        irImplicitCast(irGet(variable), paramType)
                    } else {
                        irGet(variable)
                    }
                    arguments[index] = value
                }
            }
        }

    private fun BirValueParameter.canHaveDefaultValue() =
        kind != IrParameterKind.DispatchReceiver && kind != IrParameterKind.ExtensionReceiver &&
                origin != IrDeclarationOrigin.MOVED_DISPATCH_RECEIVER && origin != IrDeclarationOrigin.MOVED_EXTENSION_RECEIVER
}
