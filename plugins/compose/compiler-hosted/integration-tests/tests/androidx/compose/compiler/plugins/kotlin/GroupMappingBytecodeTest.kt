/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package androidx.compose.compiler.plugins.kotlin

import androidx.compose.compiler.mapping.ComposeMapping
import androidx.compose.compiler.mapping.ErrorReporter
import org.jetbrains.org.objectweb.asm.ClassWriter
import org.jetbrains.org.objectweb.asm.Handle
import org.jetbrains.org.objectweb.asm.Label
import org.jetbrains.org.objectweb.asm.Opcodes
import org.jetbrains.org.objectweb.asm.Type
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GroupMappingBytecodeTest {

    @Test
    fun r8ReorderedAndSpilledComposableLambdas() {
        val mapping = ComposeMapping(ErrorReporter.Default)
        mapping.append("SampleLambdaA.class", emptyLambdaClass("SampleLambdaA"))
        mapping.append("SampleLambdaB.class", emptyLambdaClass("SampleLambdaB"))
        mapping.append("SampleScreen.class", sampleScreenClass())

        val output = buildString { mapping.writeProguardMapping(this) }
        assertTrue(output.contains("SampleScreen.content(androidx.compose.runtime.Composer,int):10:10 -> m\$111111")) {
            "Expected startRestartGroup key in mapping:\n$output"
        }
        assertTrue(output.contains("SampleLambdaA.invoke(androidx.compose.runtime.Composer,int):1:1 -> m\$222222")) {
            "Expected rememberComposableLambda key for SampleLambdaA in mapping:\n$output"
        }
        assertTrue(output.contains("SampleLambdaB.invoke(androidx.compose.runtime.Composer,int):1:1 -> m\$333333")) {
            "Expected composableLambdaInstance key for SampleLambdaB in mapping:\n$output"
        }
        assertFalse(output.contains("444444")) {
            "Expected spilled lambda key 444444 to be skipped:\n$output"
        }
    }

    private fun emptyLambdaClass(className: String): ByteArray {
        val writer = ClassWriter(ClassWriter.COMPUTE_MAXS)
        writer.visit(Opcodes.V11, Opcodes.ACC_FINAL, className, null, "java/lang/Object", null)

        writer.visitField(Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC or Opcodes.ACC_FINAL, "INSTANCE", "L$className;", null, null)
            .visitEnd()

        writer.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "(Ljava/lang/String;)V", null, null).apply {
            visitCode()
            visitVarInsn(Opcodes.ALOAD, 0)
            visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false)
            visitInsn(Opcodes.RETURN)
            visitMaxs(0, 0)
            visitEnd()
        }

        writer.visitMethod(
            Opcodes.ACC_PUBLIC,
            "invoke",
            "(Landroidx/compose/runtime/Composer;I)Lkotlin/Unit;",
            null,
            null
        ).apply {
            visitCode()
            val start = Label()
            visitLabel(start)
            visitLineNumber(1, start)
            visitFieldInsn(Opcodes.GETSTATIC, "kotlin/Unit", "INSTANCE", "Lkotlin/Unit;")
            visitInsn(Opcodes.ARETURN)
            visitMaxs(0, 0)
            visitEnd()
        }

        writer.visitEnd()
        return writer.toByteArray()
    }

    private fun sampleScreenClass(): ByteArray {
        val writer = ClassWriter(ClassWriter.COMPUTE_MAXS)
        writer.visit(Opcodes.V11, Opcodes.ACC_PUBLIC or Opcodes.ACC_FINAL, "SampleScreen", null, "java/lang/Object", null)

        writer.visitMethod(
            Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC,
            "content",
            "(Landroidx/compose/runtime/Composer;I)V",
            null,
            null
        ).apply {
            visitAnnotation("Landroidx/compose/runtime/Composable;", false).visitEnd()
            visitCode()

            // Line number interleaved between LDC key and startRestartGroup
            visitVarInsn(Opcodes.ALOAD, 0)
            visitLdcInsn(111111)
            val restartLabel = Label()
            visitLabel(restartLabel)
            visitLineNumber(10, restartLabel)
            visitMethodInsn(
                Opcodes.INVOKEINTERFACE,
                "androidx/compose/runtime/Composer",
                "startRestartGroup",
                "(I)Landroidx/compose/runtime/Composer;",
                true
            )
            visitVarInsn(Opcodes.ASTORE, 0)

            // rememberComposableLambda with ACONST_NULL capture and interleaved line numbers
            visitLdcInsn(222222)
            visitInsn(Opcodes.ICONST_1)
            val beforeNew = Label()
            visitLabel(beforeNew)
            visitLineNumber(11, beforeNew)
            visitTypeInsn(Opcodes.NEW, "SampleLambdaA")
            visitInsn(Opcodes.DUP)
            visitInsn(Opcodes.ACONST_NULL)
            visitMethodInsn(Opcodes.INVOKESPECIAL, "SampleLambdaA", "<init>", "(Ljava/lang/String;)V", false)
            visitVarInsn(Opcodes.ALOAD, 0)
            visitIntInsn(Opcodes.BIPUSH, 54)
            val beforeRemember = Label()
            visitLabel(beforeRemember)
            visitLineNumber(12, beforeRemember)
            visitMethodInsn(
                Opcodes.INVOKESTATIC,
                "androidx/compose/runtime/internal/ComposableLambdaKt",
                "rememberComposableLambda",
                "(IZLjava/lang/Object;Landroidx/compose/runtime/Composer;I)Landroidx/compose/runtime/internal/ComposableLambda;",
                false
            )
            visitInsn(Opcodes.POP)

            // composableLambdaInstance with GETSTATIC and interleaved line number
            visitLdcInsn(333333)
            visitInsn(Opcodes.ICONST_0)
            visitFieldInsn(Opcodes.GETSTATIC, "SampleLambdaB", "INSTANCE", "LSampleLambdaB;")
            val beforeInstance = Label()
            visitLabel(beforeInstance)
            visitLineNumber(13, beforeInstance)
            visitMethodInsn(
                Opcodes.INVOKESTATIC,
                "androidx/compose/runtime/internal/ComposableLambdaKt",
                "composableLambdaInstance",
                "(IZLjava/lang/Object;)Landroidx/compose/runtime/internal/ComposableLambda;",
                false
            )
            visitInsn(Opcodes.POP)

            // Spilled lambda stored to local before composableLambdaInstance (R8 full mode)
            val indyHandle = Handle(
                Opcodes.H_INVOKESTATIC,
                "SampleScreen",
                "spilledLambda",
                "(Landroidx/compose/runtime/Composer;I)Lkotlin/Unit;",
                false
            )
            val samType = Type.getMethodType("(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;")
            val implType = Type.getMethodType("(Landroidx/compose/runtime/Composer;Ljava/lang/Integer;)Lkotlin/Unit;")
            val metafactory = Handle(
                Opcodes.H_INVOKESTATIC,
                "java/lang/invoke/LambdaMetafactory",
                "metafactory",
                "(Ljava/lang/invoke/MethodHandles\$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodHandle;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/CallSite;",
                false
            )
            visitInvokeDynamicInsn("invoke", "()Lkotlin/jvm/functions/Function2;", metafactory, samType, indyHandle, implType)
            visitVarInsn(Opcodes.ASTORE, 2)
            visitLdcInsn(444444)
            visitInsn(Opcodes.ICONST_0)
            visitVarInsn(Opcodes.ALOAD, 2)
            visitMethodInsn(
                Opcodes.INVOKESTATIC,
                "androidx/compose/runtime/internal/ComposableLambdaKt",
                "composableLambdaInstance",
                "(IZLjava/lang/Object;)Landroidx/compose/runtime/internal/ComposableLambda;",
                false
            )
            visitInsn(Opcodes.POP)

            visitInsn(Opcodes.RETURN)
            visitMaxs(0, 0)
            visitEnd()
        }

        writer.visitEnd()
        return writer.toByteArray()
    }
}
