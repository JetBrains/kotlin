/*
 * Copyright 2010-2015 JetBrains s.r.o.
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
 *
 *
 * ASM: a very small and fast Java bytecode manipulation framework
 * Copyright (c) 2000-2011 INRIA, France Telecom
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 * 1. Redistributions of source code must retain the above copyright
 *    notice, this list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright
 *    notice, this list of conditions and the following disclaimer in the
 *    documentation and/or other materials provided with the distribution.
 * 3. Neither the name of the copyright holders nor the names of its
 *    contributors may be used to endorse or promote products derived from
 *    this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF
 * THE POSSIBILITY OF SUCH DAMAGE.
 *
 */
package org.jetbrains.kotlin.codegen.inline

import org.jetbrains.kotlin.codegen.optimization.common.nodeType
import org.jetbrains.kotlin.utils.SmartIdentityTable
import org.jetbrains.kotlin.utils.SmartList
import org.jetbrains.org.objectweb.asm.*
import org.jetbrains.org.objectweb.asm.tree.*
import kotlin.math.max

/**
 * This class is based on `org.objectweb.asm.MethodWriter`
 *
 * @author Eric Bruneton
 * @author Eugene Kuleshov
 * @author Denis Zharkov
 */
class MaxStackFrameSizeAndLocalsCalculator(api: Int, access: Int, descriptor: String?, mv: MethodVisitor?) :
    MaxLocalsCalculator(api, access, descriptor, mv) {

    private val basicBlocks = SmartIdentityTable<Label, BasicBlock>()
    private val stack = ArrayList<BasicBlock>()

    private var currentBlockStackDelta = 0
    private var currentBlock: BasicBlock? = BasicBlock().apply { fixInputStackSize(0) }

    // Occasionally TransformationMethodVisitor re-invokes visitMaxs (it assumes 0 could mean an invalid
    // stack size, which may or may not be false), so cache the result
    private var result = 0

    override fun visitFrame(type: Int, nLocal: Int, local: Array<Any>, nStack: Int, stack: Array<Any>) {
        throw AssertionError("We don't support visitFrame because currently nobody needs")
    }

    override fun visitInsn(opcode: Int) {
        increaseStackSize(FRAME_SIZE_CHANGE_BY_OPCODE[opcode])
        if ((opcode >= Opcodes.IRETURN && opcode <= Opcodes.RETURN) || opcode == Opcodes.ATHROW) {
            currentBlock = null
        }
        super.visitInsn(opcode)
    }

    override fun visitIntInsn(opcode: Int, operand: Int) {
        if (opcode != Opcodes.NEWARRAY) { // BIPUSH or SIPUSH
            increaseStackSize(1)
        }
        super.visitIntInsn(opcode, operand)
    }

    override fun visitVarInsn(opcode: Int, `var`: Int) {
        increaseStackSize(FRAME_SIZE_CHANGE_BY_OPCODE[opcode])
        super.visitVarInsn(opcode, `var`)
    }

    override fun visitTypeInsn(opcode: Int, type: String) {
        if (opcode == Opcodes.NEW) {
            increaseStackSize(1)
        } // else ANEWARRAY, CHECKCAST, or INSTANCEOF
        super.visitTypeInsn(opcode, type)
    }

    override fun visitFieldInsn(opcode: Int, owner: String, name: String, desc: String) {
        increaseStackSize(fieldInsnStackSizeVariation(opcode, desc))
        super.visitFieldInsn(opcode, owner, name, desc)
    }

    override fun visitMethodInsn(opcode: Int, owner: String, name: String, desc: String, itf: Boolean) {
        increaseStackSize(methodInsnStackSizeVariation(desc) + (if (opcode == Opcodes.INVOKESTATIC) 1 else 0))
        super.visitMethodInsn(opcode, owner, name, desc, itf)
    }

    override fun visitInvokeDynamicInsn(name: String, desc: String, bsm: Handle, vararg bsmArgs: Any) {
        increaseStackSize(methodInsnStackSizeVariation(desc) + 1)
        super.visitInvokeDynamicInsn(name, desc, bsm, *bsmArgs)
    }

    override fun visitJumpInsn(opcode: Int, label: Label) {
        // This is always negative so no need to update the maximum
        currentBlock?.let {
            currentBlockStackDelta += FRAME_SIZE_CHANGE_BY_OPCODE[opcode]
            it.addSuccessor(label)
            if (opcode == Opcodes.GOTO) {
                currentBlock = null
            }
        }
        super.visitJumpInsn(opcode, label)
    }

    override fun visitLabel(label: Label) {
        currentBlock?.addSuccessor(label)
        currentBlock = getBasicBlockAt(label)
        currentBlockStackDelta = 0
        super.visitLabel(label)
    }

    override fun visitLdcInsn(cst: Any?) {
        increaseStackSize(if (cst is Long || cst is Double) 2 else 1)
        super.visitLdcInsn(cst)
    }

    override fun visitTableSwitchInsn(min: Int, max: Int, dflt: Label, vararg labels: Label) {
        visitSwitchInsn(dflt, labels)
        super.visitTableSwitchInsn(min, max, dflt, *labels)
    }

    override fun visitLookupSwitchInsn(dflt: Label, keys: IntArray, labels: Array<out Label>) {
        visitSwitchInsn(dflt, labels)
        super.visitLookupSwitchInsn(dflt, keys, labels)
    }

    private fun visitSwitchInsn(dflt: Label, labels: Array<out Label>) {
        currentBlock?.let {
            --currentBlockStackDelta
            it.addSuccessor(dflt)
            for (label in labels) {
                it.addSuccessor(label)
            }
        }
        currentBlock = null
    }

    override fun visitMultiANewArrayInsn(desc: String, dims: Int) {
        increaseStackSize(dims - 1)
        super.visitMultiANewArrayInsn(desc, dims)
    }

    override fun visitMaxs(maxStack: Int, maxLocals: Int) {
        var max = result
        // Put normal path before exception handlers (this makes the failsafe below trigger less)
        stack.reverse()
        // Blocks should be entered with a consistent stack state, otherwise the frame map
        // will not be valid. This means we can use a simple DFS/BFS because the moment
        // we reach a block through any path we know the size of the stack for all paths.
        while (stack.isNotEmpty()) {
            val current = stack.removeAt(stack.lastIndex)
            val start = current.inputStackSize
            max = max(max, start + current.maxStackDelta)
            for ([successor, deltaAtJump] in current.successors) {
                // Fix-stack pseudoinstructions can sometimes cause this to go into the negative.
                // In this case we can just treat that as 0, as the fix-stack transformer
                // will reserve the extra stack space unconditionally.
                successor.fixInputStackSize(max(0, start + deltaAtJump))
            }
        }
        result = max
        super.visitMaxs(max(maxStack, max), maxLocals)
    }

    override fun visitTryCatchBlock(start: Label, end: Label, handler: Label, type: String?) {
        getBasicBlockAt(handler).fixInputStackSize(1)
        super.visitTryCatchBlock(start, end, handler, type)
    }

    private class BasicBlock {
        val successors: MutableList<Pair<BasicBlock, Int>> = SmartList()
        var inputStackSize: Int = -1 // negative means unknown because no predecessors have been processed yet
        var maxStackDelta: Int = 0
    }

    private fun getBasicBlockAt(label: Label): BasicBlock {
        return basicBlocks.getOrCreate(label) { BasicBlock() }
    }

    private fun increaseStackSize(variation: Int) {
        currentBlock?.let {
            val size = currentBlockStackDelta + variation
            if (variation > 0 && it.maxStackDelta < size) {
                it.maxStackDelta = size
            }
            currentBlockStackDelta = size
        }
    }

    private fun BasicBlock.addSuccessor(label: Label) {
        successors.add(getBasicBlockAt(label) to currentBlockStackDelta)
    }

    private fun BasicBlock.fixInputStackSize(value: Int) {
        if (inputStackSize < 0) {
            inputStackSize = value
            stack.add(this)
        } // else assert(inputStackSize == value)
    }

    /**
     * Does the same as [MaxStackFrameSizeAndLocalsCalculator] that visits the given method node, but without visiting it:
     * basic blocks are identified by indices of their labels, so they don't need to be looked up by [Label].
     */
    private class CalculatorForMethodNode(private val node: MethodNode) {
        private val instructions = node.instructions
        private val size = instructions.size()

        // A basic block is identified by the index of its label, the first basic block of the method has the index `size`.
        private val inputStackSizes = IntArray(size + 1).also { it.fill(-1) }
        private val maxStackDeltas = IntArray(size + 1)

        // Successors of a basic block are added only while it's the current one, so they follow each other.
        private val firstSuccessors = IntArray(size + 1)
        private val successorCounts = IntArray(size + 1)
        private var successors = IntArray(16)
        private var stackDeltasAtJump = IntArray(16)
        private var successorsSize = 0

        // Basic blocks with a known input stack size that are not processed yet.
        private val stack = IntArray(size + 1)
        private var stackSize = 0

        private var currentBlock = size
        private var currentBlockStackDelta = 0

        /**
         * @return the max stack size, or [UNKNOWN] if it cannot be calculated without visiting the method.
         */
        fun calculate(): Int {
            fixInputStackSize(size, 0)
            for (tryCatchBlock in node.tryCatchBlocks.orEmpty()) {
                val handler = indexOf(tryCatchBlock.handler)
                if (handler < 0) return UNKNOWN
                fixInputStackSize(handler, 1)
            }

            var index = 0
            var insn = instructions.first
            while (insn != null) {
                val opcode = insn.opcode
                when (insn.nodeType) {
                    AbstractInsnNode.LABEL -> {
                        if (currentBlock >= 0) {
                            addSuccessor(index)
                        }
                        currentBlock = index
                        currentBlockStackDelta = 0
                        firstSuccessors[index] = successorsSize
                    }
                    AbstractInsnNode.LINE, AbstractInsnNode.IINC_INSN -> {}
                    AbstractInsnNode.INSN -> {
                        increaseStackSize(FRAME_SIZE_CHANGE_BY_OPCODE[opcode])
                        if ((opcode >= Opcodes.IRETURN && opcode <= Opcodes.RETURN) || opcode == Opcodes.ATHROW) {
                            currentBlock = -1
                        }
                    }
                    AbstractInsnNode.INT_INSN ->
                        if (opcode != Opcodes.NEWARRAY) { // BIPUSH or SIPUSH
                            increaseStackSize(1)
                        }
                    AbstractInsnNode.VAR_INSN ->
                        increaseStackSize(FRAME_SIZE_CHANGE_BY_OPCODE[opcode])
                    AbstractInsnNode.TYPE_INSN ->
                        if (opcode == Opcodes.NEW) {
                            increaseStackSize(1)
                        } // else ANEWARRAY, CHECKCAST, or INSTANCEOF
                    AbstractInsnNode.FIELD_INSN ->
                        increaseStackSize(fieldInsnStackSizeVariation(opcode, (insn as FieldInsnNode).desc))
                    AbstractInsnNode.METHOD_INSN ->
                        increaseStackSize(
                            methodInsnStackSizeVariation((insn as MethodInsnNode).desc) + (if (opcode == Opcodes.INVOKESTATIC) 1 else 0)
                        )
                    AbstractInsnNode.INVOKE_DYNAMIC_INSN ->
                        increaseStackSize(methodInsnStackSizeVariation((insn as InvokeDynamicInsnNode).desc) + 1)
                    AbstractInsnNode.JUMP_INSN ->
                        if (currentBlock >= 0) {
                            // This is always negative so no need to update the maximum
                            currentBlockStackDelta += FRAME_SIZE_CHANGE_BY_OPCODE[opcode]
                            if (!addSuccessor((insn as JumpInsnNode).label)) return UNKNOWN
                            if (opcode == Opcodes.GOTO) {
                                currentBlock = -1
                            }
                        }
                    AbstractInsnNode.LDC_INSN -> {
                        val cst = (insn as LdcInsnNode).cst
                        increaseStackSize(if (cst is Long || cst is Double) 2 else 1)
                    }
                    AbstractInsnNode.TABLESWITCH_INSN ->
                        if (!visitSwitchInsn((insn as TableSwitchInsnNode).dflt, insn.labels)) return UNKNOWN
                    AbstractInsnNode.LOOKUPSWITCH_INSN ->
                        if (!visitSwitchInsn((insn as LookupSwitchInsnNode).dflt, insn.labels)) return UNKNOWN
                    AbstractInsnNode.MULTIANEWARRAY_INSN ->
                        increaseStackSize((insn as MultiANewArrayInsnNode).dims - 1)
                    else ->
                        // `visitFrame` is not supported, and there are no other instructions.
                        return UNKNOWN
                }
                insn = insn.next
                index++
            }

            var max = 0
            // Put normal path before exception handlers (this makes the failsafe below trigger less)
            stack.reverse(0, stackSize)
            // See `visitMaxs`.
            while (stackSize > 0) {
                val current = stack[--stackSize]
                val start = inputStackSizes[current]
                max = max(max, start + maxStackDeltas[current])
                val firstSuccessor = firstSuccessors[current]
                for (i in firstSuccessor until firstSuccessor + successorCounts[current]) {
                    fixInputStackSize(successors[i], max(0, start + stackDeltasAtJump[i]))
                }
            }
            return max
        }

        private fun visitSwitchInsn(dflt: LabelNode, labels: List<LabelNode>): Boolean {
            if (currentBlock >= 0) {
                --currentBlockStackDelta
                if (!addSuccessor(dflt)) return false
                for (label in labels) {
                    if (!addSuccessor(label)) return false
                }
            }
            currentBlock = -1
            return true
        }

        private fun increaseStackSize(variation: Int) {
            val block = currentBlock
            if (block >= 0) {
                val size = currentBlockStackDelta + variation
                if (variation > 0 && maxStackDeltas[block] < size) {
                    maxStackDeltas[block] = size
                }
                currentBlockStackDelta = size
            }
        }

        private fun addSuccessor(label: LabelNode): Boolean {
            val successor = indexOf(label)
            if (successor < 0) return false
            addSuccessor(successor)
            return true
        }

        private fun addSuccessor(successor: Int) {
            if (successorsSize == successors.size) {
                successors = successors.copyOf(successorsSize * 2)
                stackDeltasAtJump = stackDeltasAtJump.copyOf(successorsSize * 2)
            }
            successors[successorsSize] = successor
            stackDeltasAtJump[successorsSize] = currentBlockStackDelta
            successorsSize++
            successorCounts[currentBlock]++
        }

        private fun fixInputStackSize(block: Int, value: Int) {
            if (inputStackSizes[block] < 0) {
                inputStackSizes[block] = value
                stack[stackSize++] = block
            } // else assert(inputStackSize == value)
        }

        // Returns a negative number if the label doesn't belong to the method.
        private fun indexOf(label: LabelNode): Int {
            val index = instructions.indexOf(label)
            return if (index in 0 until size && instructions.get(index) === label) index else -1
        }
    }

    companion object {
        private const val UNKNOWN = -1

        /**
         * Calculates the max stack size of [node] in the same way as [MaxStackFrameSizeAndLocalsCalculator] does
         * when the instructions of the method are visited by it and the max stack size of the method is unknown.
         */
        fun calculateMaxStackSize(node: MethodNode): Int {
            val maxStack = CalculatorForMethodNode(node).calculate()
            if (maxStack != UNKNOWN) return maxStack

            val calculator = MaxStackFrameSizeAndLocalsCalculator(Opcodes.API_VERSION, node.access, node.desc, null)
            node.tryCatchBlocks?.forEach { it.accept(calculator) }
            node.instructions.accept(calculator)
            calculator.visitMaxs(-1, -1)
            return calculator.result
        }

        private fun fieldInsnStackSizeVariation(opcode: Int, desc: String): Int {
            val c = desc[0]
            return when (opcode) {
                Opcodes.GETSTATIC -> if (c == 'D' || c == 'J') 2 else 1
                Opcodes.PUTSTATIC -> if (c == 'D' || c == 'J') -2 else -1
                Opcodes.GETFIELD -> if (c == 'D' || c == 'J') 1 else 0
                else /* Opcodes.PUTFIELD */ -> if (c == 'D' || c == 'J') -3 else -2
            }
        }

        private fun methodInsnStackSizeVariation(desc: String): Int {
            val argSize = Type.getArgumentsAndReturnSizes(desc)
            return (argSize and 0x03) - (argSize shr 2)
        }

        private val FRAME_SIZE_CHANGE_BY_OPCODE: IntArray

        init {
            // copy-pasted from org.jetbrains.org.objectweb.asm.Frame
            val s = ("EFFFFFFFFGGFFFGGFFFEEFGFGFEEEEEEEEEEEEEEEEEEEEDEDEDDDDD"
                    + "CDCDEEEEEEEEEEEEEEEEEEEEBABABBBBDCFFFGGGEDCDCDCDCDCDCDCDCD"
                    + "CDCEEEEDDDDDDDCDCDCEFEFDDEEFFDEDEEEBDDBBDDDDDDCCCCCCCCEFED"
                    + "DDCDCDEEEEEEEEEEFEEEEEEDDEEDDEE")
            FRAME_SIZE_CHANGE_BY_OPCODE = IntArray(s.length) { s[it].code - 'E'.code }
        }
    }
}
