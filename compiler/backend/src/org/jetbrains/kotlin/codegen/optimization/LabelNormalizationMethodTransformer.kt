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
 */

package org.jetbrains.kotlin.codegen.optimization

import org.jetbrains.kotlin.codegen.optimization.common.removeEmptyCatchBlocks
import org.jetbrains.kotlin.codegen.optimization.transformer.MethodTransformer
import org.jetbrains.kotlin.utils.SmartIdentityTable
import org.jetbrains.org.objectweb.asm.tree.*

class LabelNormalizationMethodTransformer : MethodTransformer() {
    override fun transform(internalClassName: String, methodNode: MethodNode) {
        TransformerForMethod(methodNode).transform()
    }

    private class TransformerForMethod(val methodNode: MethodNode) {
        val instructions = methodNode.instructions

        // Maps the removed labels to the labels that replace them.
        val newLabelNodes = SmartIdentityTable<LabelNode, LabelNode>()

        fun transform() {
            if (removeRedundantLabels()) {
                rewriteNonLabelInstructions()
                rewriteTryCatchBlocks()
                rewriteLocalVars()
                methodNode.removeEmptyCatchBlocks()
            }
        }

        private fun removeRedundantLabels(): Boolean {
            var removedAnyLabels = false
            var thisNode = instructions.first
            while (thisNode != null) {
                if (thisNode is LabelNode) {
                    val prevNode = thisNode.previous
                    if (prevNode is LabelNode) {
                        newLabelNodes[thisNode] = prevNode
                        removedAnyLabels = true
                        thisNode = instructions.removeNodeGetNext(thisNode)
                        continue
                    }
                }
                thisNode = thisNode.next
            }
            return removedAnyLabels
        }

        private fun rewriteNonLabelInstructions() {
            var thisNode = instructions.first
            while (thisNode != null) {
                when (thisNode) {
                    is JumpInsnNode ->
                        thisNode.label = getNewOrOld(thisNode.label)
                    is LineNumberNode ->
                        thisNode.start = getNewOrOld(thisNode.start)
                    is LookupSwitchInsnNode -> {
                        thisNode.dflt = getNewOrOld(thisNode.dflt)
                        thisNode.labels.rewriteLabels()
                    }
                    is TableSwitchInsnNode -> {
                        thisNode.dflt = getNewOrOld(thisNode.dflt)
                        thisNode.labels.rewriteLabels()
                    }
                    is FrameNode -> {
                        thisNode.local?.rewriteLabels()
                        thisNode.stack?.rewriteLabels()
                    }
                }
                thisNode = thisNode.next
            }
        }

        private fun rewriteTryCatchBlocks() {
            for (tcb in methodNode.tryCatchBlocks) {
                tcb.start = getNewOrOld(tcb.start)
                tcb.end = getNewOrOld(tcb.end)
                tcb.handler = getNewOrOld(tcb.handler)
            }
        }

        private fun rewriteLocalVars() {
            for (localVar in methodNode.localVariables) {
                localVar.start = getNewOrOld(localVar.start)
                localVar.end = getNewOrOld(localVar.end)
            }
        }

        private fun <T> MutableList<T>.rewriteLabels() {
            for (i in indices) {
                val element = this[i]
                if (element is LabelNode) {
                    @Suppress("UNCHECKED_CAST")
                    this[i] = getNewOrOld(element) as T
                }
            }
        }

        private fun getNewOrOld(oldLabelNode: LabelNode): LabelNode =
            newLabelNodes[oldLabelNode] ?: oldLabelNode
    }
}

fun InsnList.removeNodeGetNext(oldNode: AbstractInsnNode): AbstractInsnNode? {
    val next = oldNode.next
    remove(oldNode)
    return next
}
