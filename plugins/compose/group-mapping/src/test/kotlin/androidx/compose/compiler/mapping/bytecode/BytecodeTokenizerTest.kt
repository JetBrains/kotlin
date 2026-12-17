/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package androidx.compose.compiler.mapping.bytecode

import androidx.compose.compiler.mapping.MethodId
import androidx.compose.compiler.mapping.bytecode.BytecodeToken.ComposableLambdaToken
import androidx.compose.compiler.mapping.group.GroupType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.InsnList
import org.objectweb.asm.tree.InsnNode
import org.objectweb.asm.tree.IntInsnNode
import org.objectweb.asm.tree.LabelNode
import org.objectweb.asm.tree.LdcInsnNode
import org.objectweb.asm.tree.LineNumberNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.TypeInsnNode
import org.objectweb.asm.tree.VarInsnNode

class BytecodeTokenizerTest {

    @Test
    fun ignoresLineNumbersInStartGroups() {
        val instructions = instructions {
            add(LdcInsnNode(111))
            line(10)
            invokeInterface(ComposeIds.Composer.startRestartGroup)

            add(LdcInsnNode(222))
            line(11)
            invokeInterface(ComposeIds.Composer.startReplaceGroup)
        }

        val groups = tokenizeBytecode(instructions, isComposable = true)
            .getOrThrow()
            .filterIsInstance<StartGroupToken>()
            .map { it.type to it.key }

        assertEquals(
            listOf(GroupType.RestartGroup to 111, GroupType.ReplaceGroup to 222),
            groups,
        )
    }

    @Test
    fun ignoresLineNumbersInComposableLambdas() {
        val instructions = instructions {
            add(LdcInsnNode(222))
            add(InsnNode(Opcodes.ICONST_1))
            line(11)
            add(TypeInsnNode(Opcodes.NEW, "SampleLambda"))
            add(InsnNode(Opcodes.DUP))
            add(VarInsnNode(Opcodes.ALOAD, 1))
            add(MethodInsnNode(Opcodes.INVOKESPECIAL, "SampleLambda", "<init>", "(Ljava/lang/String;)V", false))
            add(VarInsnNode(Opcodes.ALOAD, 0))
            add(IntInsnNode(Opcodes.BIPUSH, 54))
            line(12)
            invokeStatic(ComposeIds.Lambdas.RememberComposableLambda.methodId)

            add(LdcInsnNode(333))
            add(InsnNode(Opcodes.ICONST_0))
            add(FieldInsnNode(Opcodes.GETSTATIC, "SampleLambda", "INSTANCE", "LSampleLambda;"))
            line(13)
            invokeStatic(ComposeIds.Lambdas.ComposableLambdaInstance.methodId)
        }

        val lambdas = tokenizeBytecode(instructions, isComposable = true)
            .getOrThrow()
            .filterIsInstance<ComposableLambdaToken>()
            .map { it.key to it.handle.owner }

        assertEquals(
            listOf(222 to "SampleLambda", 333 to "SampleLambda"),
            lambdas,
        )
    }

    @Test
    fun acceptsConstantCaptureInComposableLambda() {
        val instructions = instructions {
            add(LdcInsnNode(222))
            add(InsnNode(Opcodes.ICONST_1))
            add(TypeInsnNode(Opcodes.NEW, "SampleLambda"))
            add(InsnNode(Opcodes.DUP))
            add(InsnNode(Opcodes.ACONST_NULL))
            add(MethodInsnNode(Opcodes.INVOKESPECIAL, "SampleLambda", "<init>", "(Ljava/lang/String;)V", false))
            add(VarInsnNode(Opcodes.ALOAD, 0))
            add(IntInsnNode(Opcodes.BIPUSH, 54))
            invokeStatic(ComposeIds.Lambdas.RememberComposableLambda.methodId)
        }

        val lambdas = tokenizeBytecode(instructions, isComposable = true)
            .getOrThrow()
            .filterIsInstance<ComposableLambdaToken>()
            .map { it.key to it.handle.owner }

        assertEquals(listOf(222 to "SampleLambda"), lambdas)
    }

    @Test
    fun skipsSpilledLocalComposableLambda() {
        val instructions = instructions {
            add(LdcInsnNode(444))
            add(InsnNode(Opcodes.ICONST_0))
            add(VarInsnNode(Opcodes.ALOAD, 2))
            invokeStatic(ComposeIds.Lambdas.ComposableLambdaInstance.methodId)
        }

        assertEquals(emptyList<BytecodeToken>(), tokenizeBytecode(instructions, isComposable = true).getOrThrow())
    }

    private fun instructions(build: InsnList.() -> Unit): InsnList = InsnList().apply(build)

    private fun InsnList.line(number: Int) {
        val label = LabelNode()
        add(label)
        add(LineNumberNode(number, label))
    }

    private fun InsnList.invokeInterface(method: MethodId) {
        add(MethodInsnNode(Opcodes.INVOKEINTERFACE, method.classId.value, method.methodName, method.methodDescriptor, true))
    }

    private fun InsnList.invokeStatic(method: MethodId) {
        add(MethodInsnNode(Opcodes.INVOKESTATIC, method.classId.value, method.methodName, method.methodDescriptor, false))
    }
}
