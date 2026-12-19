/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.bir

import org.jetbrains.kotlin.backend.common.lower.SpecialMethodWithDefaultInfo
import org.jetbrains.kotlin.backend.common.lower.createIrBuilder
import org.jetbrains.kotlin.backend.jvm.JvmLoweredDeclarationOrigin
import org.jetbrains.kotlin.backend.jvm.SpecialBridge
import org.jetbrains.kotlin.backend.jvm.ir.collectVisibleTypeParameters
import org.jetbrains.kotlin.backend.jvm.ir.eraseToScope
import org.jetbrains.kotlin.backend.jvm.ir.hasJvmFieldAnnotation
import org.jetbrains.kotlin.backend.jvm.lower.BridgeLowering
import org.jetbrains.kotlin.backend.jvm.lower.createThrowingStubBody
import org.jetbrains.kotlin.backend.jvm.mapping.MethodSignatureMapper
import org.jetbrains.kotlin.bir.*
import org.jetbrains.kotlin.codegen.AsmUtil
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.UNDEFINED_OFFSET
import org.jetbrains.kotlin.ir.builders.*
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.name.Name
import org.jetbrains.org.objectweb.asm.Type
import org.jetbrains.org.objectweb.asm.commons.Method

/**
 * `BridgeLowering` on BIR. The classes come from the index and are lowered in the order of the IR lowering, inner classes first.
 *
 * Which bridges a class needs is decided by the code of the IR lowering: it only reads the signatures of functions
 * and their overridden functions in all files, and it is asked about the IR declarations, which show the current signatures.
 * Every change it requests is made on the BIR tree.
 */
internal class BirBridgeLowering(context: BirJvmContext) : BirLoweringPhase(context) {
    override val replaces: String get() = "BridgeLowering"

    private val classes = key<BirClass>()
    private val bridges = Bridges()

    override fun lower(file: BirFile) {
        session.traverseInTreeOrder(classes, enter = { true }, exit = { bridges.lower(context.ir(it)) })
    }

    private inner class Bridges : BridgeLowering(this@BirBridgeLowering.context.irContext) {
        private val session get() = this@BirBridgeLowering.session
        private val birContext get() = this@BirBridgeLowering.context

        override fun IrValueParameter.changeType(newType: IrType) {
            bir<BirValueParameter>().type = newType
            session.syncHeaders()
        }

        override fun IrClass.removeFunction(function: IrSimpleFunction) {
            bir<BirClass>().declarations.remove(function.bir<BirSimpleFunction>())
            session.syncHeaders()
        }

        override fun IrClass.addAbstractMethodStub(irFunction: IrSimpleFunction): IrSimpleFunction {
            val irClass = bir<BirClass>()
            val source = irFunction.bir<BirSimpleFunction>()
            val stub = newBirFunction(source.startOffset, source.endOffset, source.origin, source.name, source.returnType)
            stub.updateFrom(source)
            stub.modality = Modality.ABSTRACT
            stub.origin = JvmLoweredDeclarationOrigin.ABSTRACT_BRIDGE_STUB
            stub.isFakeOverride = false
            irClass.declarations.add(stub)
            // If the function is a property accessor, we need to mark the abstract stub as a property accessor as well.
            // However, we cannot link in the new function as the new accessor for the property, since there might still
            // be references to the original fake override stub.
            stub.copyCorrespondingPropertyFrom(source)
            irClass.thisReceiver?.let { stub.parameters += it.copyTo(stub) }
            stub.parameters += source.nonDispatchParameters.map { it.copyTo(stub) }
            stub.overriddenSymbols = source.overriddenSymbols.toList()
            return birContext.ir(stub)
        }

        private fun BirSimpleFunction.copyCorrespondingPropertyFrom(source: BirSimpleFunction) {
            val property = source.correspondingPropertySymbol?.owner ?: return
            val target = this
            val copy = BirPropertyImpl().apply {
                initOffsets(property.startOffset, property.endOffset)
                markFilled()
                name = property.name
                origin = property.origin
                visibility = property.visibility
                modality = Modality.FINAL
                isVar = property.isVar
                isConst = property.isConst
                isLateinit = property.isLateinit
                isDelegated = property.isDelegated
                isExternal = property.isExternal
                isExpect = property.isExpect
                isFakeOverride = property.isFakeOverride
                containerSource = property.containerSource
            }
            copy.parent = target.parent
            copy.annotations = property.annotations
            when {
                property.getter === source -> copy.getter = target
                property.setter === source -> copy.setter = target
                else -> error("Orphaned property getter/setter: ${source.name}")
            }
            target.correspondingPropertySymbol = copy.symbol
        }

        override fun IrClass.addBridge(bridge: Bridge, target: IrSimpleFunction): IrSimpleFunction {
            val irClass = bir<BirClass>()
            val function = newBirFunction(
                startOffset = irClass.startOffset,
                endOffset = irClass.startOffset,
                origin = IrDeclarationOrigin.BRIDGE,
                name = Name.identifier(bridge.signature.name),
                returnType = bridge.overridden.returnType.eraseTypeParameters(),
                modality = Modality.OPEN,
                isSuspend = bridge.overridden.isSuspend,
            )
            irClass.declarations.add(function)
            session.copyAttributes(function, target.bir<BirSimpleFunction>())
            function.copyParametersWithErasure(irClass, bridge.overridden.bir())
            function.copyBridgeAnnotationsIfNeeded(bridge.overridden, target, bridge.isErroneous)

            val irBridge = birContext.ir(function)
            val resolvedFakeOverride = target.resolveFakeOverride()
            val resolvedCorrespondingProperty = resolvedFakeOverride?.correspondingPropertySymbol?.owner

            // If target is a throwing stub, bridge also should just throw UnsupportedOperationException.
            // Otherwise, it might throw ClassCastException when downcasting bridge argument to expected type.
            // See KT-49765
            val body = if (target.isThrowingStub()) {
                createThrowingStubBody(context, irBridge)
            } else if (resolvedCorrespondingProperty?.hasJvmFieldAnnotation() == true) {
                // @JvmField properties do not get accessors on their own, so there is nothing to delegate to.
                val backingField = resolvedCorrespondingProperty.backingField!!
                context.createIrBuilder(irBridge.symbol, irBridge.startOffset, irBridge.endOffset).run {
                    val expr = when (resolvedFakeOverride) {
                        resolvedCorrespondingProperty.getter ->
                            irCastIfNeeded(irGetField(irGet(irBridge.parameters[0]), backingField), irBridge.returnType)
                        resolvedCorrespondingProperty.setter ->
                            irSetField(
                                irGet(irBridge.parameters[0]), backingField, irCastIfNeeded(irGet(irBridge.parameters[1]), backingField.type)
                            )
                        else -> error("resolved fake override must be either getter or setter")
                    }
                    irExprBody(expr)
                }
            } else {
                context.createIrBuilder(irBridge.symbol, irBridge.startOffset, irBridge.endOffset).run {
                    irExprBody(delegatingCall(irBridge, target))
                }
            }
            function.body = session.importIr(body) as BirBody

            if (!bridge.overridden.returnType.isTypeParameterWithPrimitiveUpperBound()) {
                // The generated bridge method overrides all of the symbols which were overridden by its overrides.
                // This is technically wrong, but it's necessary to generate a method which maps to the same signature.
                val inheritedOverrides = bridge.overriddenSymbols
                    .flatMapTo(mutableSetOf()) { it.owner.overriddenSymbols }
                val redundantOverrides = inheritedOverrides.flatMapTo(mutableSetOf()) {
                    it.owner.allOverridden().map { override -> override.symbol }
                }
                function.overriddenSymbols = inheritedOverrides.filter { it !in redundantOverrides }.map { it.owner.bir<BirSimpleFunction>() }
            }
            return birContext.ir(function)
        }

        override fun IrSimpleFunction.isThrowingStub(): Boolean {
            if (this.origin != IrDeclarationOrigin.IR_BUILTINS_STUB &&
                this.origin != IrDeclarationOrigin.BRIDGE &&
                this.origin != IrDeclarationOrigin.BRIDGE_SPECIAL
            ) {
                return false
            }
            val function = bir<BirSimpleFunction>()
            if ((function as BirElementBase).isExternalView) {
                // The view of a function of another file has no body.
                val body = this.body as? IrBlockBody ?: return false
                if (body.statements.size != 1) return false
                val irCall = body.statements[0] as? IrCall ?: return false
                return irCall.symbol == context.symbols.throwUnsupportedOperationException
            }
            val body = function.body as? BirBlockBody ?: return false
            if (body.statements.size != 1) return false
            val call = body.statements[0] as? BirCall ?: return false
            return (call.symbol as BirElementBase).sourceIr === context.symbols.throwUnsupportedOperationException.owner
        }

        override fun IrClass.addSpecialBridge(specialBridge: SpecialBridge, target: IrSimpleFunction): IrSimpleFunction {
            val irClass = bir<BirClass>()
            val function = newBirFunction(
                startOffset = irClass.startOffset,
                endOffset = irClass.startOffset,
                origin = if (specialBridge.isSynthetic) IrDeclarationOrigin.BRIDGE else IrDeclarationOrigin.BRIDGE_SPECIAL,
                name = Name.identifier(specialBridge.signature.name),
                returnType = specialBridge.substitutedReturnType?.eraseToScope(target.parentAsClass)
                    ?: specialBridge.overridden.returnType.eraseTypeParameters(),
                modality = if (specialBridge.isFinal) Modality.FINAL else Modality.OPEN,
            )
            irClass.declarations.add(function)
            function.copyParametersWithErasure(irClass, specialBridge.overridden.bir(), specialBridge.substitutedParameterTypes)
            function.copyBridgeAnnotationsIfNeeded(specialBridge.overridden, target, true)

            val irBridge = birContext.ir(function)
            val body = context.createIrBuilder(irBridge.symbol, irBridge.startOffset, irBridge.endOffset).irBlockBody {
                specialBridge.methodInfo?.let { info ->
                    irBridge.nonDispatchParameters
                        .take(info.argumentsToCheck)
                        .forEach {
                            +parameterTypeCheck(it, target.parameters[it.indexInParameters].type, info.defaultValueGenerator(irBridge))
                        }
                }
                +irReturn(delegatingCall(irBridge, target, specialBridge.superQualifierSymbol))
            }
            function.body = session.importIr(body) as BirBody

            if (specialBridge.isOverriding) {
                function.overriddenSymbols = listOf(specialBridge.overridden.bir<BirSimpleFunction>())
            }

            if (MethodSignatureMapper.shouldBoxSingleValueParameterForSpecialCaseOfRemove(birContext.ir(function))) {
                function.parameters.last().let {
                    it.type = it.type.makeNullable()
                }
            }
            return birContext.ir(function)
        }

        override fun IrSimpleFunction.rewriteSpecialMethodBody(
            ourSignature: Method,
            specialOverrideSignature: Method,
            specialOverrideInfo: SpecialMethodWithDefaultInfo,
        ) {
            val irFunction = this
            val function = bir<BirSimpleFunction>()
            // If there is an existing function that would conflict with a special bridge signature, insert the special bridge
            // code directly as a prelude in the existing method.
            if (specialOverrideSignature == ourSignature) {
                val argumentsToCheck = nonDispatchParameters.take(specialOverrideInfo.argumentsToCheck)
                val shouldGenerateParameterChecks = argumentsToCheck.any { !it.type.isNullable() }
                if (shouldGenerateParameterChecks) {
                    // Rewrite the body to check if arguments have wrong type. If so, return the default value, otherwise,
                    // use the existing function body.
                    val builder = context.createIrBuilder(symbol)
                    val newBody = BirBlockBodyImpl(UNDEFINED_OFFSET, UNDEFINED_OFFSET)
                    // Change the parameter types to be Any? so that null checks are not generated. The checks
                    // we insert here make them superfluous.
                    for (parameter in argumentsToCheck) {
                        val parameterType = parameter.type
                        if (!parameterType.isNullable()) {
                            parameter.bir<BirValueParameter>().type = parameterType.makeNullable()
                            session.syncHeaders()
                            val check = builder.parameterTypeCheck(parameter, parameterType, specialOverrideInfo.defaultValueGenerator(irFunction))
                            newBody.statements.add(session.importIr(check) as BirStatement)
                        }
                    }

                    // After the checks, insert the original method body.
                    when (val body = function.body) {
                        is BirExpressionBody -> newBody.statements.add(
                            BirReturnImpl(UNDEFINED_OFFSET, UNDEFINED_OFFSET, context.irBuiltIns.nothingType, function.symbol, body.expression)
                        )
                        is BirBlockBody -> newBody.statements.addAll(body.statements.toList())
                        is BirSyntheticBody -> error("Synthetic body is not supported: ${function.name}")
                        else -> {}
                    }
                    function.body = newBody
                }
            } else {
                // If the signature of this method will be changed in the output to take a boxed argument instead of a primitive,
                // rewrite the argument so that code will be generated for a boxed argument and not a primitive.
                nonDispatchParameters.forEachIndexed { i, p ->
                    if (AsmUtil.isPrimitive(context.defaultTypeMapper.mapType(p.type)) && ourSignature.argumentTypes[i].sort == Type.OBJECT) {
                        p.bir<BirValueParameter>().type = p.type.makeNullable()
                    }
                }
            }
            session.syncHeaders()
        }

        // Copies annotations from the bridge target to the bridge function, see the IR lowering for the rules.
        private fun BirSimpleFunction.copyBridgeAnnotationsIfNeeded(
            overridden: IrSimpleFunction,
            target: IrSimpleFunction,
            isSpecialOrErroneous: Boolean,
        ) {
            if (!useEnhancedBridges) return

            if (isSpecialOrErroneous && (target.origin == IrDeclarationOrigin.IR_EXTERNAL_DECLARATION_STUB || target.isFakeOverride)) {
                return
            }
            // from the overridden methods, only @Throws is copied
            annotations = overridden.copyAnnotations { it.isThrowsAnnotation() } + target.copyAnnotations(ignoredMethodAnnotationsFilter)
            returnType = returnType.withFilteredAnnotationsFrom(target.returnType)

            for ([bridgeParameter, targetParameter] in this.parameters zip target.parameters) {
                bridgeParameter.annotations = targetParameter.copyAnnotations(userIgnoredAnnotationsFilter)
                bridgeParameter.type = bridgeParameter.type.withFilteredAnnotationsFrom(targetParameter.type)
            }
        }

        private fun BirSimpleFunction.copyParametersWithErasure(
            irClass: BirClass,
            from: BirSimpleFunction,
            substitutedParameterTypes: List<IrType>? = null,
        ) {
            val target = this
            val visibleTypeParameters = collectVisibleTypeParameters(birContext.ir(target))
            parameters = from.parameters.mapIndexed { index, param ->
                if (param.kind == IrParameterKind.DispatchReceiver) {
                    // This is a workaround for a bug affecting fake overrides. Sometimes we encounter fake overrides
                    // with dispatch receivers pointing at a superclass instead of the current class.
                    irClass.thisReceiver!!.copyTo(target)
                } else {
                    val substitutedType = substitutedParameterTypes?.get(index)
                    param.copyTo(
                        target,
                        startOffset = target.startOffset,
                        endOffset = target.endOffset,
                        type = (substitutedType?.eraseToScope(visibleTypeParameters) ?: param.type.eraseTypeParameters()),
                        // Currently there are no special bridge methods with vararg parameters, so we don't track substituted vararg element types.
                        varargElementType = param.varargElementType?.eraseToScope(visibleTypeParameters),
                        // If the parameter has a default value, replace it with a stub, as if this function is coming from an external dependency.
                        defaultValue = if (param.defaultValue != null) {
                            BirExpressionBodyImpl(
                                UNDEFINED_OFFSET, UNDEFINED_OFFSET,
                                BirErrorExpressionImpl(
                                    UNDEFINED_OFFSET, UNDEFINED_OFFSET, param.type, "Stub expression for default value of ${param.name}"
                                )
                            )
                        } else null,
                    )
                }
            }
        }
    }
}
