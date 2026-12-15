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

package org.jetbrains.kotlin.codegen

import org.jetbrains.kotlin.codegen.inline.nodeText
import org.jetbrains.kotlin.codegen.inline.wrapWithMaxLocalCalc
import org.jetbrains.org.objectweb.asm.MethodVisitor
import org.jetbrains.org.objectweb.asm.Opcodes
import org.jetbrains.org.objectweb.asm.tree.MethodNode

abstract class TransformationMethodVisitor(
    private val delegate: MethodVisitor,
    access: Int,
    name: String,
    desc: String,
    signature: String?,
    exceptions: Array<out String>?,
    api: Int = Opcodes.API_VERSION
) : MethodVisitor(api) {
    private val methodNode = MethodNode(access, name, desc, signature, exceptions).apply {
        localVariables = ArrayList(5)
    }

    init {
        mv = wrapWithMaxLocalCalc(methodNode)
    }

    override fun visitEnd() {
        // force mv to calculate maxStack/maxLocals in case it didn't yet done
        if (methodNode.maxLocals <= 0 || methodNode.maxStack <= 0) {
            mv.visitMaxs(-1, -1)
        }

        super.visitEnd()

        transformAndAccept(methodNode)
    }

    /**
     * Does the same as `node.accept(this)`, but transforms the given [node] in place instead of copying it
     * to the method node of this visitor first.
     *
     * @return `false` if [node] cannot be transformed in place; nothing is done in this case.
     */
    fun acceptInPlace(node: MethodNode): Boolean {
        if (node.instructions.size() == 0 ||
            // `maxStack` and `maxLocals` are not calculated (e.g. for `$$forInline` methods).
            node.maxLocals <= 0 || node.maxStack <= 0 ||
            node.access != methodNode.access || node.name != methodNode.name || node.desc != methodNode.desc ||
            // Something is already visited by this visitor, and it would be lost.
            !methodNode.isEmpty()
        ) return false
        transformAndAccept(node)
        return true
    }

    private fun MethodNode.isEmpty(): Boolean =
        instructions.size() == 0 && tryCatchBlocks.isNullOrEmpty() && localVariables.isNullOrEmpty() &&
                parameters == null && annotationDefault == null && attrs == null &&
                visibleAnnotations == null && invisibleAnnotations == null &&
                visibleTypeAnnotations == null && invisibleTypeAnnotations == null &&
                visibleAnnotableParameterCount == 0 && invisibleAnnotableParameterCount == 0 &&
                visibleParameterAnnotations == null && invisibleParameterAnnotations == null &&
                visibleLocalVariableAnnotations == null && invisibleLocalVariableAnnotations == null

    private fun transformAndAccept(methodNode: MethodNode) {
        try {
            if (shouldBeTransformed(methodNode)) {
                performTransformations(methodNode)
            }

            methodNode.accept(EndIgnoringMethodVisitorDecorator(Opcodes.API_VERSION, delegate))


            // In case of empty instructions list MethodNode.accept doesn't call visitLocalVariables of delegate
            // So we just do it here
            if (methodNode.instructions.size() == 0
                // MethodNode does not create a list of variables for abstract methods, so we would get NPE in accept() instead
                && (delegate !is MethodNode || methodNode.localVariables != null)
            ) {
                val localVariables = methodNode.localVariables
                // visits local variables
                val n = localVariables?.size ?: 0
                for (i in 0 until n) {
                    localVariables!![i].accept(delegate)
                }
            }

            delegate.visitEnd()
        } catch (t: Throwable) {
            throw CompilationException("Couldn't transform method node:\n" + methodNode.nodeText, t, null)
        }
    }

    protected abstract fun performTransformations(methodNode: MethodNode)

    /**
     * You can use it when you need to ignore visit end
     */
    private class EndIgnoringMethodVisitorDecorator(api: Int, mv: MethodVisitor) : MethodVisitor(api, mv) {

        override fun visitEnd() {
        }
    }

    private fun shouldBeTransformed(node: MethodNode): Boolean {
        return node.instructions.size() > 0
    }
}
