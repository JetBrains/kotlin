/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.codegen

import com.intellij.psi.PsiElement
import org.jetbrains.kotlin.backend.jvm.JvmLoweredDeclarationOrigin
import org.jetbrains.kotlin.backend.jvm.ir.fileParent
import org.jetbrains.kotlin.backend.jvm.ir.isInlineOnly
import org.jetbrains.kotlin.backend.jvm.ir.isInlineParameter
import org.jetbrains.kotlin.backend.jvm.ir.unwrapRichInlineLambda
import org.jetbrains.kotlin.backend.jvm.localClassType
import org.jetbrains.kotlin.backend.jvm.mapping.IrCallableMethod
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.codegen.*
import org.jetbrains.kotlin.codegen.AsmUtil.isPrimitive
import org.jetbrains.kotlin.codegen.coroutines.withInstructionAdapter
import org.jetbrains.kotlin.codegen.inline.*
import org.jetbrains.kotlin.codegen.optimization.common.findPreviousOrNull
import org.jetbrains.kotlin.codegen.optimization.common.intConstantOrError
import org.jetbrains.kotlin.codegen.optimization.common.isMeaningful
import org.jetbrains.kotlin.codegen.state.GenerationState
import org.jetbrains.kotlin.codegen.state.KotlinTypeMapperBase
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.util.dump
import org.jetbrains.kotlin.ir.util.getPackageFragment
import org.jetbrains.kotlin.ir.util.isSuspend
import org.jetbrains.kotlin.ir.util.isSuspendFunction
import org.jetbrains.kotlin.resolve.jvm.AsmTypes
import org.jetbrains.kotlin.resolve.jvm.jvmSignature.JvmMethodSignature
import org.jetbrains.kotlin.utils.exceptions.rethrowIntellijPlatformExceptionIfNeeded
import org.jetbrains.org.objectweb.asm.Label
import org.jetbrains.org.objectweb.asm.Opcodes
import org.jetbrains.org.objectweb.asm.Type
import org.jetbrains.org.objectweb.asm.commons.Method
import org.jetbrains.org.objectweb.asm.tree.*
import kotlin.math.max

class IrInlineCodegen(
    private val codegen: ExpressionCodegen,
    private val state: GenerationState,
    private val function: IrFunction,
    private val jvmSignature: JvmMethodSignature,
    private val typeParameterMappings: TypeParameterMappings,
    private val sourceCompiler: SourceCompilerForInline,
    private val reifiedTypeInliner: ReifiedTypeInliner,
    private val markInlinedSuspensionPointAsUnitReturning: Boolean,
    // Whether this is the call to the underlying function in a `$default` stub, which
    // could not be handled because the two disagree on the JVM parameter layout. See KT-89206.
    private val isDefaultStubCallToImplementation: Boolean,
) : IrInlineCallGenerator {

    private val inlineArgumentsInPlace = canInlineArgumentsInPlace()
    private val invocationParamBuilder = ParametersBuilder.newBuilder()
    private val maskValues = ArrayList<Int>()
    private val varIndicesOfMaskableParameters = ArrayList<Int>()
    private var nextParameterVarIndex = 0
    private var maskStartIndex = -1
    private var methodHandleInDefaultMethodIndex = -1
    private val initialFrameSize = codegen.frameMap.currentSize

    override fun genInlineCall(
        callableMethod: IrCallableMethod,
        codegen: ExpressionCodegen,
        expression: IrFunctionAccessExpression,
        isInsideIfCondition: Boolean,
    ) {
        var nodeAndSmap: SMAPAndMethodNode? = null
        try {
            nodeAndSmap = sourceCompiler.compileInlineFunction(jvmSignature).apply {
                node.preprocessSuspendMarkers(forInline = true, keepFakeContinuation = false)
            }
            dropCopyOfVarargArrayBuiltAtCallSite(nodeAndSmap.node)
            val result = inlineCall(nodeAndSmap, function.isInlineOnly(), expression)
            leaveTemps()
            codegen.propagateChildReifiedTypeParametersUsages(result.reifiedTypeParametersUsages)
            codegen.markLineNumberAfterInlineIfNeeded(isInsideIfCondition)
            state.factory.removeClasses(result.calcClassesToRemove())
        } catch (e: CompilationException) {
            throw e
        } catch (e: InlineException) {
            throw CompilationException(
                "Couldn't inline method call: ${sourceCompiler.callElementText}",
                e, sourceCompiler.callElement as? PsiElement
            )
        } catch (e: Exception) {
            rethrowIntellijPlatformExceptionIfNeeded(e)
            throw CompilationException(
                "Couldn't inline method call: ${sourceCompiler.callElementText}\nMethod: ${nodeAndSmap?.node?.nodeText}",
                e, sourceCompiler.callElement as? PsiElement
            )
        }
    }

    /**
     * Spreading a vararg parameter (`*values`) is compiled into `Arrays.copyOf(values, values.length)`, so that the
     * callee cannot modify the array the caller owns. A vararg argument is always a freshly built array at the call
     * site, so when the parameter array is loaded only for its null check and for that single copy, nobody observes
     * the array afterwards and the callee may receive the array itself.
     */
    private fun dropCopyOfVarargArrayBuiltAtCallSite(node: MethodNode) {
        val parameter = function.parameters.singleOrNull { it.varargElementType != null } ?: return
        val parameterSlot = varargParameterSlot(node, parameter) ?: return

        var arrayLoad: VarInsnNode? = null
        var secondLoad: VarInsnNode? = null
        var arrayLength: AbstractInsnNode? = null
        var copyOfCall: AbstractInsnNode? = null

        var insn: AbstractInsnNode? = node.instructions.first
        while (insn != null) {
            val current = insn
            val copyOf = current as? MethodInsnNode
            if (copyOf != null && copyOf.opcode == Opcodes.INVOKESTATIC &&
                copyOf.owner == "java/util/Arrays" && copyOf.name == "copyOf"
            ) {
                val arrayLengthCandidate = copyOf.previous
                val secondLoadCandidate = arrayLengthCandidate?.previous as? VarInsnNode
                val firstLoadCandidate = secondLoadCandidate?.previous as? VarInsnNode
                val argumentTypes = Type.getArgumentTypes(copyOf.desc)
                if (arrayLengthCandidate is InsnNode && arrayLengthCandidate.opcode == Opcodes.ARRAYLENGTH &&
                    secondLoadCandidate != null && secondLoadCandidate.opcode == Opcodes.ALOAD &&
                    firstLoadCandidate != null && firstLoadCandidate.opcode == Opcodes.ALOAD &&
                    firstLoadCandidate.`var` == parameterSlot && secondLoadCandidate.`var` == parameterSlot &&
                    argumentTypes.size == 2 && argumentTypes[0].sort == Type.ARRAY && argumentTypes[1] == Type.INT_TYPE
                ) {
                    // More than one candidate: don't guess which one belongs to the parameter.
                    if (arrayLoad != null) return
                    arrayLoad = firstLoadCandidate
                    secondLoad = secondLoadCandidate
                    arrayLength = arrayLengthCandidate
                    copyOfCall = copyOf
                }
            }
            insn = current.next
        }

        val firstLoad = arrayLoad ?: return

        // Any other load of the parameter array would observe what the callee does with it.
        var otherInsn: AbstractInsnNode? = node.instructions.first
        while (otherInsn != null) {
            val current = otherInsn
            if (current is VarInsnNode && current.opcode == Opcodes.ALOAD && current.`var` == parameterSlot &&
                current !== firstLoad && current !== secondLoad && !current.isNullCheckOfParameter()
            ) {
                return
            }
            otherInsn = current.next
        }

        // Drop 'aload v; arraylength; invokestatic Arrays.copyOf', keeping the array load itself.
        node.instructions.remove(secondLoad)
        node.instructions.remove(arrayLength)
        node.instructions.remove(copyOfCall)
    }

    private fun VarInsnNode.isNullCheckOfParameter(): Boolean {
        val name = next as? LdcInsnNode ?: return false
        val check = name.next as? MethodInsnNode ?: return false
        return check.opcode == Opcodes.INVOKESTATIC && check.owner == "kotlin/jvm/internal/Intrinsics" &&
                check.name == "checkNotNullParameter"
    }

    /** Slot of [parameter] in the inline function's own bytecode, i.e. before it gets remapped to the call site. */
    private fun varargParameterSlot(node: MethodNode, parameter: IrValueParameter): Int? {
        val argumentTypes = Type.getArgumentTypes(node.desc)
        var slot = if (node.access and Opcodes.ACC_STATIC != 0) 0 else 1
        var argumentIndex = 0
        for (valueParameter in function.parameters) {
            // The dispatch receiver is 'this' and does not appear in the method descriptor.
            if (valueParameter.kind == IrParameterKind.DispatchReceiver) continue
            if (argumentIndex >= argumentTypes.size) return null
            if (valueParameter === parameter) return slot
            slot += argumentTypes[argumentIndex++].size
        }
        return null
    }

    override fun beforeCallStart() {
        if (inlineArgumentsInPlace) {
            codegen.visitor.addInplaceCallStartMarker()
        }
    }

    override fun afterCallEnd() {
        if (inlineArgumentsInPlace) {
            codegen.visitor.addInplaceCallEndMarker()
        }
    }

    override fun genValueAndPut(
        irValueParameter: IrValueParameter,
        argumentExpression: IrExpression,
        parameterType: Type,
        codegen: ExpressionCodegen,
        blockInfo: BlockInfo,
    ) {
        val thisParameterVarIndex = nextParameterVarIndex
        nextParameterVarIndex += parameterType.size

        if (irValueParameter.kind != DispatchReceiver &&
            irValueParameter.kind != ExtensionReceiver &&
            irValueParameter.origin != IrDeclarationOrigin.MOVED_DISPATCH_RECEIVER &&
            irValueParameter.origin != IrDeclarationOrigin.MOVED_EXTENSION_RECEIVER
        ) {
            varIndicesOfMaskableParameters.add(thisParameterVarIndex)
        }

        val inlineLambda = argumentExpression.unwrapRichInlineLambda()
        if (inlineLambda != null) {
            val lambdaInfo = IrExpressionLambdaImpl(codegen, inlineLambda)
            invocationParamBuilder.addNextValueParameter(
                parameterType,
                true,
                null,
                irValueParameter.indexInParameters
            ).functionalArgument = lambdaInfo
            lambdaInfo.generateLambdaBody(sourceCompiler)
            lambdaInfo.reference.boundValues.forEachIndexed { index, ir ->
                val param = lambdaInfo.capturedVars[index]
                val onStack = codegen.genOrGetLocal(ir, param.type, ir.type, BlockInfo(), eraseType = false)
                putCapturedToLocalVal(onStack, param, ir.type)
            }
        } else {
            val isInlineParameter = irValueParameter.isInlineParameter()
            val kind = when {
                irValueParameter.origin == IrDeclarationOrigin.MASK_FOR_DEFAULT_FUNCTION ->
                    ValueKind.DEFAULT_MASK
                irValueParameter.origin == IrDeclarationOrigin.METHOD_HANDLER_IN_DEFAULT_FUNCTION ->
                    ValueKind.METHOD_HANDLE_IN_DEFAULT
                argumentExpression is IrContainerExpression && argumentExpression.origin == IrStatementOrigin.DEFAULT_VALUE ->
                    if (isInlineParameter)
                        ValueKind.DEFAULT_INLINE_PARAMETER
                    else
                        ValueKind.DEFAULT_PARAMETER
                isInlineParameter && irValueParameter.type.isSuspendFunction() ->
                    if (argumentExpression.isReadOfInlineLambda())
                        ValueKind.READ_OF_INLINE_LAMBDA_FOR_INLINE_SUSPEND_PARAMETER
                    else
                        ValueKind.READ_OF_OBJECT_FOR_INLINE_SUSPEND_PARAMETER
                else ->
                    ValueKind.GENERAL
            }

            val onStack = when (kind) {
                ValueKind.METHOD_HANDLE_IN_DEFAULT ->
                    StackValue.Constant(null, AsmTypes.OBJECT_TYPE)
                ValueKind.DEFAULT_MASK ->
                    StackValue.Constant((argumentExpression as IrConst).value, Type.INT_TYPE)
                ValueKind.DEFAULT_PARAMETER, ValueKind.DEFAULT_INLINE_PARAMETER ->
                    StackValue.createDefaultValue(parameterType)
                else -> {
                    if (inlineArgumentsInPlace) {
                        codegen.visitor.addInplaceArgumentStartMarker()
                    }
                    // When stopping at a breakpoint placed in an inline function, arguments which reuse an existing
                    //   local will not be visible in the debugger, so this is suitable only for:
                    //   * Belongs to InlineOnly inline functions and is not an extension parameter.
                    //     2           // <-- Breakpoint here must point at the extension receiver line number, not let line number
                    //         .let {}
                    //   * Inline parameters.
                    //   * Continuation argument.
                    //   * An unchanged `$default` stub parameter whose slot already has a local variable table entry.
                    val argValue = if (
                        (irValueParameter.parent as IrDeclaration).isInlineOnly() && irValueParameter.kind != IrParameterKind.ExtensionReceiver ||
                        irValueParameter.isInlineParameter() ||
                        irValueParameter.origin == JvmLoweredDeclarationOrigin.CONTINUATION_CLASS ||
                        isDefaultStubCallToImplementation
                    ) {
                        codegen.genOrGetLocal(argumentExpression, parameterType, irValueParameter.type, blockInfo, eraseType = true)
                    } else {
                        codegen.gen(argumentExpression, parameterType, irValueParameter.type, blockInfo)
                        StackValue.OnStack(parameterType, irValueParameter.type)
                    }
                    // StackValue.Local hasn't materialized on the stack yet, postpone adding END marker
                    if (inlineArgumentsInPlace && argValue !is StackValue.Local) {
                        codegen.visitor.addInplaceArgumentEndMarker()
                    }
                    argValue
                }
            }

            fun addInplaceArgumentEndMarkerIfPostponed() {
                if (onStack is StackValue.Local) codegen.visitor.addInplaceArgumentEndMarker()
            }

            val expectedType = JvmKotlinType(parameterType, irValueParameter.type)

            if (kind === ValueKind.DEFAULT_MASK || kind === ValueKind.METHOD_HANDLE_IN_DEFAULT) {
                assert(onStack is StackValue.Constant) { "Additional default method argument should be constant, but $onStack" }
                val constantValue = (onStack as StackValue.Constant).value
                if (kind === ValueKind.DEFAULT_MASK) {
                    assert(constantValue is Int) { "Mask should be of Integer type, but $constantValue" }
                    maskValues.add(constantValue as Int)
                    if (maskStartIndex == -1) {
                        maskStartIndex = thisParameterVarIndex
                    }
                } else {
                    assert(constantValue == null) { "Additional method handle for default argument should be null, but " + constantValue!! }
                    methodHandleInDefaultMethodIndex = maskStartIndex + maskValues.size
                }
                return
            }

            val info = when (irValueParameter.kind) {
                IrParameterKind.ExtensionReceiver, IrParameterKind.DispatchReceiver -> invocationParamBuilder.addNextParameter(
                    expectedType.type, false
                )
                IrParameterKind.Regular, IrParameterKind.Context -> invocationParamBuilder.addNextValueParameter(
                    expectedType.type, false, null, irValueParameter.indexInParameters
                )
            }

            info.functionalArgument = when (kind) {
                ValueKind.READ_OF_INLINE_LAMBDA_FOR_INLINE_SUSPEND_PARAMETER ->
                    NonInlineArgumentForInlineSuspendParameter.INLINE_LAMBDA_AS_VARIABLE
                ValueKind.READ_OF_OBJECT_FOR_INLINE_SUSPEND_PARAMETER ->
                    NonInlineArgumentForInlineSuspendParameter.OTHER
                ValueKind.DEFAULT_INLINE_PARAMETER ->
                    DefaultValueOfInlineParameter
                else -> null
            }

            when {
                kind === ValueKind.DEFAULT_PARAMETER || kind === ValueKind.DEFAULT_INLINE_PARAMETER -> {
                    codegen.frameMap.enterTemp(info.type) // the inline function will put the value into this slot
                    addInplaceArgumentEndMarkerIfPostponed()
                }
                onStack.isLocalWithNoBoxing(expectedType, codegen.typeMapper) -> {
                    info.remapValue = onStack
                    addInplaceArgumentEndMarkerIfPostponed()
                }
                else -> {
                    onStack.put(info.type, expectedType.irType, codegen.visitor, codegen.typeMapper)
                    addInplaceArgumentEndMarkerIfPostponed()
                    codegen.visitor.store(codegen.frameMap.enterTemp(info.type), info.type)
                }
            }
        }
    }

    private fun isInlinedToInlineFunInKotlinRuntime(): Boolean {
        val callee = codegen.irFunction
        return callee.isInline && callee.getPackageFragment().packageFqName.startsWith(StandardNames.BUILT_INS_PACKAGE_NAME)
    }

    private fun canInlineArgumentsInPlace(): Boolean {
        if (!function.isInlineOnly()) return false
        if (function.parameters.isEmpty()) return false
        if (function.parameters.any { it.isInlineParameter() }) return false

        return canInlineArgumentsInPlace(sourceCompiler.compileInlineFunction(jvmSignature).node)
    }

    private fun inlineCall(nodeAndSmap: SMAPAndMethodNode, isInlineOnly: Boolean, expression: IrFunctionAccessExpression): InlineResult {
        val node = nodeAndSmap.node
        if (maskStartIndex != -1) {
            val parameters = invocationParamBuilder.buildParameters()
            val infos = expandMaskConditionsAndUpdateVariableNodes(
                node, varIndicesOfMaskableParameters, maskStartIndex, maskValues, methodHandleInDefaultMethodIndex,
                parameters.parameters.filter { it.functionalArgument === DefaultValueOfInlineParameter }
                    .mapTo<_, _, MutableCollection<Int>>(mutableSetOf()) { parameters.getDeclarationSlot(it) }
            )
            for (info in infos) {
                val lambda = DefaultLambda(
                    info, sourceCompiler, node.name.substringBeforeLast("\$default"), codegen.context.irBuiltIns.anyNType,
                )
                parameters.getParameterByDeclarationSlot(info.offset).functionalArgument = lambda
                if (info.needReification) {
                    lambda.reifiedTypeParametersUsages.mergeAll(reifiedTypeInliner.reifyInstructions(lambda.node.node))
                }
                for (captured in lambda.capturedVars) {
                    val param = invocationParamBuilder.addCapturedParam(captured, captured.fieldName, false)
                    param.remapValue = StackValue.Local(codegen.frameMap.enterTemp(param.type), param.type, null)
                    param.isSynthetic = true
                }
            }
        }

        if (codegen.irFunction.isSuspend) {
            val suspendGenericCallMarkers = node.instructions.filter { isBeforeSuspendGenericCallMarker(it) }
            suspendGenericCallMarkers.forEach {
                require(expression.typeArguments.size == 1) { "Expected single type argument for inlined suspend function's with INLINE_MARKER_BEFORE_SUSPEND_GENERIC_CALL" }
                if (expression.typeArguments.single()!!.isUnit()) {
                    // replace inlined INLINE_MARKER_BEFORE_SUSPEND_GENERIC_CALL with INLINE_MARKER_BEFORE_SUSPEND_UNIT_CALL
                    node.instructions.insert(it, withInstructionAdapter {
                        addBeforeSuspendUnitCallMarker(this)
                    })
                    node.instructions.remove(it.previous)
                    node.instructions.remove(it)
                } else if (!expression.isGenericCallWithCallersSingleTypeParameter(codegen.irFunction)) {
                    // delete the marker
                    node.instructions.remove(it.previous)
                    node.instructions.remove(it)
                } // else keep the marker
            }

            if (suspendGenericCallMarkers.isEmpty() && markInlinedSuspensionPointAsUnitReturning) {
                // the old version of "suspendCoroutine" TCO support, to be removed soon
                node.instructions.firstOrNull { isBeforeSuspendMarker(it) }?.let {
                    node.instructions.insert(it, withInstructionAdapter {
                        addBeforeSuspendUnitCallMarker(this)
                    })
                }
            }
        }

        val reificationResult = reifiedTypeInliner.reifyInstructions(node)

        val parameters = invocationParamBuilder.buildParameters()

        val info = RootInliningContext(
            state.config, codegen.inlineNameGenerator.subGenerator(jvmSignature.asmMethod.name),
            sourceCompiler, sourceCompiler.inlineCallSiteInfo, reifiedTypeInliner, typeParameterMappings,
            codegen.inlineScopesGenerator, codegen.typeMapper,
        )

        val sourceMapper = sourceCompiler.sourceMapper
        val sourceInfo = sourceMapper.sourceInfo!!
        val lastLineNumber = codegen.lastLineNumber
        val callSite = SourcePosition(lastLineNumber, sourceInfo.sourceFileName!!, sourceInfo.pathOrCleanFQN)
        info.inlineScopesGenerator?.apply {
            // No line number may have been generated yet, e.g., for a delegate initializer in `<clinit>`.
            currentCallSiteLineNumber = when {
                lastLineNumber >= 0 -> lastLineNumber
                expression.startOffset >= 0 -> codegen.irFunction.fileParent.fileEntry.getLineNumber(expression.startOffset) + 1
                else -> 0
            }
        }
        val inliner = MethodInliner(
            state,
            node,
            parameters,
            info,
            FieldRemapper(null, null, parameters),
            sourceCompiler.isCallInsideSameModuleAsCallee,
            { "Method inlining " + sourceCompiler.callElementText },
            SourceMapCopier(sourceMapper, nodeAndSmap.classSMAP, callSite),
            info.callSiteInfo,
            isInlineOnlyMethod = isInlineOnly,
            !isInlinedToInlineFunInKotlinRuntime(),
            maskStartIndex,
            maskStartIndex + maskValues.size,
            skipLineNumbers = codegen.isNoLineNumberScope,
            skipParameterLocalVariables = isDefaultStubCallToImplementation,
        ) //with captured

        val remapper = LocalVarRemapper(parameters, initialFrameSize)

        val adapter = createEmptyMethodNode()
        //hack to keep linenumber info, otherwise jdi will skip begin of linenumber chain
        adapter.visitInsn(Opcodes.NOP)

        val result = inliner.doInline(adapter, remapper, true, mapOf(), codegen.finallyDepth)
        result.reifiedTypeParametersUsages.mergeAll(reificationResult)

        val infos = MethodInliner.processReturns(adapter, sourceCompiler.getContextLabels(), null)
        generateAndInsertFinallyBlocks(
            adapter, infos, (remapper.remap(parameters.argsSizeOnStack).value as StackValue.Local).index
        )
        if (!sourceCompiler.isFinallyMarkerRequired) {
            removeFinallyMarkers(adapter)
        }

        // In case `codegen.visitor` is `<clinit>`, initializer for the `$assertionsDisabled` field
        // needs to be inserted before the code that actually uses it.
        if (info.generateAssertField) {
            // May be inlining code into `<clinit>`, in which case it's too late to modify the IR and
            // `generateAssertFieldIfNeeded` will return a statement for which we need to emit bytecode.
            val isClInit = sourceCompiler.inlineCallSiteInfo.method.name == "<clinit>"
            codegen.classCodegen.generateAssertFieldIfNeeded(isClInit)?.accept(codegen, BlockInfo())?.discard()
        }

        val shouldSpillStack = node.requiresEmptyStackOnEntry()
        if (shouldSpillStack) {
            addInlineMarker(codegen.visitor, true)
        }
        adapter.accept(MethodBodyVisitor(codegen.visitor))
        if (shouldSpillStack) {
            addInlineMarker(codegen.visitor, false)
        }

        PrivateTypeFromNonPrivateInlineUsageChecker.check(codegen.irFunction, expression, function, adapter, codegen.context)

        return result
    }

    private fun generateAndInsertFinallyBlocks(
        intoNode: MethodNode,
        insertPoints: List<MethodInliner.PointForExternalFinallyBlocks>,
        offsetForFinallyLocalVar: Int,
    ) {
        if (!sourceCompiler.hasFinallyBlocks()) return

        val extensionPoints = insertPoints.associateBy { it.beforeIns }
        val processor = DefaultProcessor(intoNode, offsetForFinallyLocalVar)

        var curFinallyDepth = codegen.finallyDepth
        var curInstr: AbstractInsnNode? = intoNode.instructions.first
        var curLineNumber = -1
        while (curInstr != null) {
            processor.processInstruction(curInstr, true)
            if (isFinallyStart(curInstr)) {
                //TODO depth index calc could be more precise
                curFinallyDepth = curInstr.previous.intConstantOrError
            } else if (curInstr is LineNumberNode) {
                curLineNumber = curInstr.line
            }

            val extension = extensionPoints[curInstr]
            if (extension != null) {
                var nextFreeLocalIndex = processor.nextFreeLocalIndex
                for (local in processor.localVarsMetaInfo.currentIntervals) {
                    val size = Type.getType(local.node.desc).size
                    nextFreeLocalIndex = max(offsetForFinallyLocalVar + local.node.index + size, nextFreeLocalIndex)
                }

                // `generateFinallyBlocks` will first emit a store instruction if return type is not Unit.
                // Remove the last LineNumberNode if its only effect will be on that store instruction.
                curInstr.findPreviousOrNull { it is LineNumberNode || it.isMeaningful }
                    ?.takeIf { it is LineNumberNode }
                    ?.let(intoNode.instructions::remove)

                val start = Label()
                val finallyNode = createEmptyMethodNode()
                finallyNode.visitLabel(start)
                val mark = codegen.frameMap.skipTo(nextFreeLocalIndex)
                sourceCompiler.generateFinallyBlocks(
                    finallyNode, curFinallyDepth, extension.returnType, extension.finallyIntervalEnd.label, extension.jumpTarget
                )
                if (curLineNumber != -1) {
                    val label = Label()
                    finallyNode.visitLabel(label)
                    finallyNode.visitLineNumber(curLineNumber, label)
                }
                mark.dropTo()
                insertNodeBefore(finallyNode, intoNode, curInstr)

                val splitBy = SimpleInterval(start.info as LabelNode, extension.finallyIntervalEnd)
                processor.tryBlocksMetaInfo.splitAndRemoveCurrentIntervals(splitBy, true)
                processor.localVarsMetaInfo.splitAndRemoveCurrentIntervals(splitBy, true)
                finallyNode.localVariables.forEach {
                    processor.localVarsMetaInfo.addNewInterval(LocalVarNodeWrapper(it))
                }
            }

            curInstr = curInstr.next
        }

        processor.substituteTryBlockNodes(intoNode)
        processor.substituteLocalVarTable(intoNode)
    }

    override fun leaveTemps() {
        invocationParamBuilder.listAllParams().asReversed().forEach { param ->
            if (!param.isSkippedOrRemapped || CapturedParamInfo.isSynthetic(param)) {
                codegen.frameMap.leaveTemp(param.type)
            }
        }
    }

    private fun putCapturedToLocalVal(stackValue: StackValue, capturedParam: CapturedParamDesc, irType: IrType?) {
        val info = invocationParamBuilder.addCapturedParam(capturedParam, capturedParam.fieldName, false)
        val asmType = info.type
        if (stackValue.isLocalWithNoBoxing(JvmKotlinType(asmType, irType), codegen.typeMapper)) {
            info.remapValue = stackValue
        } else {
            stackValue.put(asmType, irType, codegen.visitor, codegen.typeMapper)
            val index = codegen.frameMap.enterTemp(asmType)
            codegen.visitor.store(index, asmType)
            info.remapValue = StackValue.Local(index, asmType, null)
            info.isSynthetic = true
        }
    }

    companion object {
        private fun StackValue.isLocalWithNoBoxing(expected: JvmKotlinType, typeMapper: KotlinTypeMapperBase): Boolean =
            this is StackValue.Local &&
                    isPrimitive(expected.type) == isPrimitive(type) &&
                    !StackValue.requiresInlineClassBoxingOrUnboxing(type, irType, expected.type, expected.irType, typeMapper)

        // Stack spilling before inline function call is required if the inlined bytecode has:
        //   1. try-catch blocks - otherwise the stack spilling before and after them will not be correct;
        //   2. suspension points - again, the stack spilling around them is otherwise wrong;
        //   3. loops - OpenJDK cannot JIT-optimize between loop iterations if the stack is not empty.
        // Instead of checking for loops precisely, we just check if there are any backward jumps -
        // that is, a jump from instruction #i to instruction #j where j < i.
        private fun MethodNode.requiresEmptyStackOnEntry(): Boolean = tryCatchBlocks.isNotEmpty() ||
                instructions.any { isBeforeSuspendMarker(it) || isBeforeInlineSuspendMarker(it) || isBackwardsJump(it) }

        private fun MethodNode.isBackwardsJump(insn: AbstractInsnNode): Boolean = when (insn) {
            is JumpInsnNode -> isBackwardsJump(insn, insn.label)
            is LookupSwitchInsnNode ->
                insn.dflt?.let { to -> isBackwardsJump(insn, to) } == true || insn.labels.any { to -> isBackwardsJump(insn, to) }
            is TableSwitchInsnNode ->
                insn.dflt?.let { to -> isBackwardsJump(insn, to) } == true || insn.labels.any { to -> isBackwardsJump(insn, to) }
            else -> false
        }

        private fun MethodNode.isBackwardsJump(from: AbstractInsnNode, to: LabelNode): Boolean =
            instructions.indexOf(to) < instructions.indexOf(from)
    }
}

class IrExpressionLambdaImpl(
    codegen: ExpressionCodegen,
    val reference: IrRichFunctionReference,
) : ExpressionLambda(), IrExpressionLambda {
    override val nonRegularParametersCount: Int = (function.parameters.drop(reference.boundValues.size))
        .count { parameter -> parameter.kind != IrParameterKind.Regular }

    val function: IrFunction
        get() = reference.invokeFunction

    override val hasDispatchReceiver: Boolean
        get() = false

    // This name doesn't actually matter: it is used internally to tell this lambda's captured
    // arguments apart from any other scope's. So long as it's unique, any value is fine.
    // This particular string slightly aids in debugging internal compiler errors as it at least
    // points towards the function containing the lambda.
    override val lambdaClassType: Type = reference.localClassType
        ?: throw AssertionError("callable reference ${reference.dump()} has no name in context")

    override val capturedVars: List<CapturedParamDesc>
    override val invokeMethod: Method
    override val invokeMethodParameters: List<IrType?>
    override val invokeMethodReturnType: IrType

    init {
        val asmMethod = codegen.methodSignatureMapper.mapAsmMethod(function)
        val capturedParameters = function.parameters.take(reference.boundValues.size)
        val captureStart = nonRegularParametersCount
        val captureEnd = captureStart + capturedParameters.size
        capturedVars = capturedParameters.mapIndexed { index, parameter ->
            val isSuspend = parameter.isInlineParameter() && parameter.type.isSuspendFunction()
            val type = asmMethod.argumentTypes[captureStart + index]
            val isLoadable = with(codegen.classCodegen) { parameter.type.isValhallaLoadable(type.descriptor, owner = null) }
            capturedParamDesc(parameter.name.asString(), type, isSuspend, isLoadable)
        }
        // The parameter list should include the continuation if this is a suspend lambda. In the IR backend,
        // the lambda is suspend iff the inline function's parameter is marked suspend, so FunctionN.invoke call
        // inside the inline function already has a (real) continuation value as the last argument.
        val freeParameters = function.parameters.let { it.take(captureStart) + it.drop(captureEnd) }
        val freeAsmParameters = asmMethod.argumentTypes.let { it.take(captureStart) + it.drop(captureEnd) }
        // The return type, on the other hand, should be the original type if this is a suspend lambda that returns
        // an unboxed inline class value so that the inliner will box it (FunctionN.invoke should return a boxed value).
        val unboxedReturnType = function.originalReturnTypeOfSuspendFunctionReturningUnboxedInlineClass()
        val unboxedAsmReturnType = unboxedReturnType?.let(codegen.typeMapper::mapType)
        invokeMethod = Method(asmMethod.name, unboxedAsmReturnType ?: asmMethod.returnType, freeAsmParameters.toTypedArray())
        invokeMethodParameters = freeParameters.map { it.type }
        invokeMethodReturnType = unboxedReturnType ?: function.returnType
    }
}

private enum class ValueKind {
    GENERAL,
    DEFAULT_PARAMETER,
    DEFAULT_INLINE_PARAMETER,
    DEFAULT_MASK,
    METHOD_HANDLE_IN_DEFAULT,
    READ_OF_INLINE_LAMBDA_FOR_INLINE_SUSPEND_PARAMETER,
    READ_OF_OBJECT_FOR_INLINE_SUSPEND_PARAMETER
}
