/*
 * Copyright 2010-2016 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.jetbrains.kotlin.codegen.optimization.boxing

import org.jetbrains.kotlin.codegen.inline.ReifiedTypeInliner
import org.jetbrains.kotlin.codegen.inline.operationKind
import org.jetbrains.kotlin.codegen.optimization.OptimizationMethodVisitor
import org.jetbrains.kotlin.codegen.optimization.common.FastMethodAnalyzer
import org.jetbrains.kotlin.codegen.optimization.common.isLoadOperation
import org.jetbrains.kotlin.codegen.optimization.fixStack.peekWords
import org.jetbrains.kotlin.codegen.optimization.fixStack.top
import org.jetbrains.kotlin.codegen.optimization.transformer.MethodTransformer
import org.jetbrains.org.objectweb.asm.Opcodes
import org.jetbrains.org.objectweb.asm.Type
import org.jetbrains.org.objectweb.asm.tree.AbstractInsnNode
import org.jetbrains.org.objectweb.asm.tree.FieldInsnNode
import org.jetbrains.org.objectweb.asm.tree.InsnList
import org.jetbrains.org.objectweb.asm.tree.InsnNode
import org.jetbrains.org.objectweb.asm.tree.LdcInsnNode
import org.jetbrains.org.objectweb.asm.tree.MethodInsnNode
import org.jetbrains.org.objectweb.asm.tree.MethodNode
import org.jetbrains.org.objectweb.asm.tree.analysis.Frame
import org.jetbrains.org.objectweb.asm.tree.analysis.SourceInterpreter
import org.jetbrains.org.objectweb.asm.tree.analysis.SourceValue
import java.util.*

private typealias Transformation = (AbstractInsnNode) -> Unit

class PopBackwardPropagationTransformer : MethodTransformer() {
    override fun transform(internalClassName: String, methodNode: MethodNode) {
        if (methodNode.instructions.none { it.isPopThatMayBeOptimized() }) return
        if (!OptimizationMethodVisitor.canBeOptimizedUsingSourceInterpreter(methodNode)) return
        Transformer(methodNode).transform()
    }

    /**
     * Every transformation performed by [Transformer] is triggered by a `POP` instruction, so there is nothing to do without `POP`s.
     *
     * Moreover, a `POP` immediately preceded by a call of a non-void method (which is not a primitive boxing) is never optimized:
     * such `POP` is not a jump target, so the only source of the popped value is that call,
     * and a call cannot be fused with `POP` (see [Transformer.longerWhenFusedWithPop]).
     * It is the most common kind of `POP` (a call used as a statement), so it's worth checking for it here
     * to avoid a data flow analysis with [SourceInterpreter].
     */
    private fun AbstractInsnNode.isPopThatMayBeOptimized(): Boolean {
        if (opcode != Opcodes.POP) return false
        val source = previous
        return !(source is MethodInsnNode && !source.desc.endsWith(")V") && !source.isPrimitiveBoxing())
    }

    private class Transformer(val methodNode: MethodNode) {
        private val REPLACE_WITH_NOP: Transformation = { insnList.set(it, InsnNode(Opcodes.NOP)) }
        private val REPLACE_WITH_POP1: Transformation = { insnList.set(it, InsnNode(Opcodes.POP)) }
        private val REPLACE_WITH_POP2: Transformation = { insnList.set(it, InsnNode(Opcodes.POP2)) }
        private val INSERT_POP1_AFTER: Transformation = { insnList.insert(it, InsnNode(Opcodes.POP)) }
        private val INSERT_POP2_AFTER: Transformation = { insnList.insert(it, InsnNode(Opcodes.POP2)) }
        private val REMOVE_REIFIED_OPERATION: Transformation = { insnList.removeReifiedOperation(it) }

        private val insnList = methodNode.instructions
        private val insns = insnList.toArray()

        private val dontTouchInsnIndices = BitSet(insns.size)

        fun transform() {
            val frames = FastMethodAnalyzer("fake", methodNode, HazardsTrackingInterpreter()).analyze()
            for ([i, insn] in insns.withIndex()) {
                val frame = frames[i] ?: continue
                when (insn.opcode) {
                    Opcodes.POP ->
                        frame.top()?.let { input ->
                            // If this POP won't be removed, other POPs that touch the same values have to stay as well.
                            if (input.insns.any { it.shouldKeep() } || input.longerWhenFusedWithPop()) {
                                input.insns.markAsDontTouch()
                            }
                        }
                    Opcodes.POP2 -> frame.peekWords(2)?.forEach { it.insns.markAsDontTouch() }
                    Opcodes.DUP_X1 -> frame.peekWords(1, 1)?.forEach { it.insns.markAsDontTouch() }
                    Opcodes.DUP2_X1 -> frame.peekWords(2, 1)?.forEach { it.insns.markAsDontTouch() }
                    Opcodes.DUP_X2 -> frame.peekWords(1, 2)?.forEach { it.insns.markAsDontTouch() }
                    Opcodes.DUP2_X2 -> frame.peekWords(2, 2)?.forEach { it.insns.markAsDontTouch() }
                }
            }

            val transformations = hashMapOf<AbstractInsnNode, Transformation>()
            for ([i, insn] in insns.withIndex()) {
                val frame = frames[i] ?: continue
                if (insn.opcode == Opcodes.POP) {
                    val input = frame.top() ?: continue
                    if (input.insns.none { it.shouldKeep() }) {
                        transformations[insn] = REPLACE_WITH_NOP
                        input.insns.forEach {
                            if (it !in transformations) {
                                transformations[it] = it.combineWithPop(frames, input.size)
                            }
                        }
                    }
                }
            }
            for ([insn, transformation] in transformations.entries) {
                transformation(insn)
            }
        }

        private inner class HazardsTrackingInterpreter : SourceInterpreter(Opcodes.API_VERSION) {
            override fun naryOperation(insn: AbstractInsnNode, values: MutableList<out SourceValue>): SourceValue {
                for (value in values) {
                    value.insns.markAsDontTouch()
                }
                return super.naryOperation(insn, values)
            }

            override fun copyOperation(insn: AbstractInsnNode, value: SourceValue): SourceValue {
                value.insns.markAsDontTouch()
                return super.copyOperation(insn, value)
            }

            override fun unaryOperation(insn: AbstractInsnNode, value: SourceValue): SourceValue {
                value.insns.markAsDontTouch()
                return super.unaryOperation(insn, value)
            }

            override fun binaryOperation(insn: AbstractInsnNode, value1: SourceValue, value2: SourceValue): SourceValue {
                value1.insns.markAsDontTouch()
                value2.insns.markAsDontTouch()
                return super.binaryOperation(insn, value1, value2)
            }

            override fun ternaryOperation(
                insn: AbstractInsnNode,
                value1: SourceValue,
                value2: SourceValue,
                value3: SourceValue
            ): SourceValue {
                value1.insns.markAsDontTouch()
                value2.insns.markAsDontTouch()
                value3.insns.markAsDontTouch()
                return super.ternaryOperation(insn, value1, value2, value3)
            }
        }

        private fun Collection<AbstractInsnNode>.markAsDontTouch() {
            forEach {
                dontTouchInsnIndices[insnList.indexOf(it)] = true
            }
        }

        private fun SourceValue.longerWhenFusedWithPop() = insns.fold(0) { x, insn ->
            when {
                insn.isPurePush() -> x - 1
                insn.isReifiedOperationPlaceholderConstant() -> x - 4
                insn.isPrimitiveBoxing() || insn.isPrimitiveTypeConversion() -> x
                else -> x + 1
            }
        } > 0

        private fun AbstractInsnNode.combineWithPop(frames: Array<out Frame<SourceValue>?>, resultSize: Int): Transformation =
            when {
                isReifiedOperationPlaceholderConstant() -> REMOVE_REIFIED_OPERATION
                isPurePush() -> REPLACE_WITH_NOP
                isPrimitiveBoxing() || isPrimitiveTypeConversion() -> {
                    val index = insnList.indexOf(this)
                    val frame = frames[index] ?: throw AssertionError("dead instruction #$index used by non-dead instruction")
                    val input = frame.top() ?: throw AssertionError("coercion instruction at #$index has no input")
                    when (input.size) {
                        1 -> REPLACE_WITH_POP1
                        2 -> REPLACE_WITH_POP2
                        else -> throw AssertionError("Unexpected pop value size: ${input.size}")
                    }
                }
                else ->
                    when (resultSize) {
                        1 -> INSERT_POP1_AFTER
                        2 -> INSERT_POP2_AFTER
                        else -> throw AssertionError("Unexpected pop value size: $resultSize")
                    }
            }

        private fun AbstractInsnNode.shouldKeep() =
            dontTouchInsnIndices[insnList.indexOf(this)]
    }
}

fun AbstractInsnNode.isPop() =
    opcode == Opcodes.POP || opcode == Opcodes.POP2

fun AbstractInsnNode.isUnitInstance() =
    opcode == Opcodes.GETSTATIC && this is FieldInsnNode && owner == "kotlin/Unit" && name == "INSTANCE"

fun AbstractInsnNode.isPrimitiveTypeConversion() =
    opcode in Opcodes.I2L..Opcodes.I2S

fun AbstractInsnNode.isLdcForReifiedJavaClass(): Boolean {
    val marker = (previous as? MethodInsnNode)?.takeIf { ReifiedTypeInliner.isOperationReifiedMarker(it) } ?: return false
    return opcode == Opcodes.LDC && this is LdcInsnNode && this.cst is Type && marker.operationKind == ReifiedTypeInliner.OperationKind.JAVA_CLASS
}

fun AbstractInsnNode.isNullForReifiedTypeOf(): Boolean {
    val marker = (previous as? MethodInsnNode)?.takeIf { ReifiedTypeInliner.isOperationReifiedMarker(it) } ?: return false
    return opcode == Opcodes.ACONST_NULL && marker.operationKind == ReifiedTypeInliner.OperationKind.TYPE_OF
}

fun AbstractInsnNode.isReifiedOperationPlaceholderConstant(): Boolean =
    isLdcForReifiedJavaClass() || isNullForReifiedTypeOf()

fun AbstractInsnNode.isLdcOfSize2(): Boolean =
    opcode == Opcodes.LDC && this is LdcInsnNode && (this.cst is Double || this.cst is Long)

fun InsnList.removeReifiedOperation(placeholderConstant: AbstractInsnNode) {
    set(placeholderConstant.previous.previous.previous, InsnNode(Opcodes.NOP)) // operation kind
    set(placeholderConstant.previous.previous, InsnNode(Opcodes.NOP)) // type argument
    set(placeholderConstant.previous, InsnNode(Opcodes.NOP)) // marker
    set(placeholderConstant, InsnNode(Opcodes.NOP)) // placeholder constant
}

/**
 * A pure push is an instruction that:
 * - Has no side effects
 * - Modifies the stack: ... -> ... value
 * - Is not a trailing part of a multi-instruction sequence (such as a reification marker)
 */
fun AbstractInsnNode.isPurePush(): Boolean = isPurePushOfSize1() || isPurePushOfSize2()

/**
 * A pure push of size 1 is an instruction that:
 * - Has no side effects
 * - Modifies the stack: ... -> ... value[size = 1]
 * - Is not a trailing part of a multi-instruction sequence (such as a reification marker)
 */
fun AbstractInsnNode.isPurePushOfSize1(): Boolean =
    (opcode == Opcodes.ACONST_NULL && !isNullForReifiedTypeOf()) ||
            opcode in Opcodes.ICONST_M1..Opcodes.ICONST_5 ||
            opcode in Opcodes.FCONST_0..Opcodes.FCONST_2 ||
            (opcode == Opcodes.BIPUSH || opcode == Opcodes.SIPUSH) ||
            (opcode == Opcodes.LDC && !isLdcOfSize2() && !isLdcForReifiedJavaClass()) ||
            (opcode == Opcodes.ILOAD || opcode == Opcodes.FLOAD || opcode == Opcodes.ALOAD) ||
            isUnitInstance()

/**
 * A pure push of size 2 is an instruction that:
 * - Has no side effects
 * - Modifies the stack: ... -> ... value[size = 2]
 * - Is not a trailing part of a multi-instruction sequence (such as a reification marker)
 */
fun AbstractInsnNode.isPurePushOfSize2(): Boolean =
    isLdcOfSize2() ||
            opcode == Opcodes.LCONST_0 || opcode == Opcodes.LCONST_1 ||
            opcode == Opcodes.DCONST_0 || opcode == Opcodes.DCONST_1 ||
            opcode == Opcodes.LLOAD ||
            opcode == Opcodes.DLOAD

