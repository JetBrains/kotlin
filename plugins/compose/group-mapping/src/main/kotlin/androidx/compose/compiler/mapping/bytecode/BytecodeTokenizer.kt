/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package androidx.compose.compiler.mapping.bytecode

import androidx.compose.compiler.mapping.MethodId
import androidx.compose.compiler.mapping.bytecode.BytecodeToken.*
import org.objectweb.asm.Handle
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.*

internal sealed interface BytecodeTokenizer {
    fun nextToken(context: TokenizerContext): Result<BytecodeToken>?
}

internal data class TokenizerContext(
    val instructions: InsnList,
    var index: Int = 0,
) {
    fun advance(count: Int = 1): Boolean {
        index += count
        return index < instructions.size()
    }

    operator fun get(i: Int): AbstractInsnNode? =
        try {
            instructions.get(index + i)
        } catch (_: IndexOutOfBoundsException) {
            null
        }

    fun previousInstructionIndex(steps: Int, startIndex: Int = index): Int? {
        var current = startIndex
        var remaining = steps
        while (remaining > 0) {
            current--
            if (current < 0) return null
            if (instructions.get(current).opcode >= 0) {
                remaining--
            }
        }
        return current
    }

    fun previousInstruction(steps: Int, startIndex: Int = index): AbstractInsnNode? =
        previousInstructionIndex(steps, startIndex)?.let { instructions.get(it) }
}


private class CompositeInstructionTokenizer(
    val children: List<BytecodeTokenizer>
) : BytecodeTokenizer {
    constructor(vararg children: BytecodeTokenizer) : this(children.toList())

    override fun nextToken(context: TokenizerContext): Result<BytecodeToken>? {
        return children.firstNotNullOfOrNull { tokenizer ->
            tokenizer.nextToken(context)
        }
    }
}

private class SingleInstructionTokenizer(
    private val token: (instruction: AbstractInsnNode) -> BytecodeToken?
) : BytecodeTokenizer {
    override fun nextToken(context: TokenizerContext): Result<BytecodeToken>? {
        val instruction = context[0] ?: return null
        return Result.success(token(instruction) ?: return null)
    }
}

private val GroupTokenizer by lazy {
    CompositeInstructionTokenizer(
        LineTokenizer,
        StartRestartGroupTokenizer,
        StartReplaceGroupTokenizer,
        ComposableLambdaTokenizer
    )
}

private val LineTokenizer = SingleInstructionTokenizer { instruction ->
    if (instruction is LineNumberNode) {
        LineToken(instruction)
    } else {
        null
    }
}

private object StartRestartGroupTokenizer : BytecodeTokenizer {
    override fun nextToken(context: TokenizerContext): Result<BytecodeToken>? {
        val expectedMethodInsn = context[0] ?: return null

        if (expectedMethodInsn is MethodInsnNode &&
            MethodId(expectedMethodInsn) == ComposeIds.Composer.startRestartGroup
        ) {
            val expectedLdc = context.previousInstruction(1)
            val keyValue = expectedLdc?.intValueOrNull()
                ?: return tokenizerError("Failed parsing startRestartGroup token: expected key value")

            return Result.success(
                StartRestartGroup(keyValue, listOf(expectedMethodInsn))
            )
        }

        return null
    }
}

private object StartReplaceGroupTokenizer : BytecodeTokenizer {
    override fun nextToken(context: TokenizerContext): Result<BytecodeToken>? {
        val expectedMethodInsn = context[0] ?: return null

        if (expectedMethodInsn is MethodInsnNode) {
            val method = MethodId(expectedMethodInsn)
            if (method == ComposeIds.Composer.startReplaceGroup || method == ComposeIds.Composer.startReplaceableGroup) {
                val expectedLdc = context.previousInstruction(1)
                val keyValue = expectedLdc?.intValueOrNull()
                    ?: return tokenizerError("Failed parsing startReplaceGroup token: expected key value, got ${expectedLdc?.opcode}")

                return Result.success(
                    StartReplaceGroup(keyValue, listOf(expectedMethodInsn))
                )
            }
        }

        return null
    }
}

private object ComposableLambdaTokenizer : BytecodeTokenizer {
    fun MethodId.toComposableLambda(): ComposeIds.Lambdas? =
        ComposeIds.Lambdas.values().firstOrNull {
            it.methodId == this
        }

    override fun nextToken(context: TokenizerContext): Result<BytecodeToken>? {
        val composableLambdaInvoke = context[0]
        if (composableLambdaInvoke !is MethodInsnNode) return null
        val methodId = MethodId(composableLambdaInvoke)
        val composableLambda = methodId.toComposableLambda() ?: return null

        val lambdaIndex = context.previousInstructionIndex(composableLambda.lambdaOffset) ?: return null
        val lambdaInsn = context.instructions.get(lambdaIndex)
        when (lambdaInsn) {
            is InvokeDynamicInsnNode -> {
                val desc = JvmDescriptor.fromString(lambdaInsn.desc)
                val keyStartIndex = capturesStartIndex(context, lambdaIndex, desc).getOrElse {
                    return Result.failure(it)
                }

                val keyValue = readKey(
                    context = context,
                    stepsBack = composableLambda.keyOffset,
                    startIndex = keyStartIndex,
                    composableLambda = composableLambda
                ).getOrElse { return Result.failure(it) }

                val handle = lambdaInsn.bsmArgs.getOrNull(1) as? Handle ?: return null

                return Result.success(
                    ComposableLambdaToken(
                        key = keyValue,
                        handle = handle,
                        isIndy = true,
                        instructions = listOf(composableLambdaInvoke)
                    )
                )
            }
            is MethodInsnNode -> {
                if (lambdaInsn.opcode != Opcodes.INVOKESPECIAL) return tokenizerError(
                    "Failed parsing $composableLambda: expected INVOKESPECIAL for lambda call, got ${lambdaInsn.opcode}"
                )

                val desc = JvmDescriptor.fromString(lambdaInsn.desc)
                val keyStartIndex = capturesStartIndex(context, lambdaIndex, desc).getOrElse {
                    return Result.failure(it)
                }

                val keyValue = readKey(
                    context = context,
                    stepsBack = /* new + dup */ 2 + composableLambda.keyOffset,
                    startIndex = keyStartIndex,
                    composableLambda = composableLambda
                ).getOrElse { return Result.failure(it) }

                val handle = Handle(
                    Opcodes.H_INVOKESPECIAL,
                    lambdaInsn.owner,
                    lambdaInsn.name,
                    lambdaInsn.desc,
                    lambdaInsn.itf
                )

                return Result.success(
                    ComposableLambdaToken(
                        key = keyValue,
                        handle = handle,
                        isIndy = false,
                        instructions = listOf(composableLambdaInvoke)
                    )
                )
            }
            is FieldInsnNode -> {
                if (lambdaInsn.opcode != Opcodes.GETSTATIC) {
                    return tokenizerError("Failed parsing $composableLambda: expected GETSTATIC, but got ${lambdaInsn.opcode}")
                }

                val keyValue = readKey(
                    context = context,
                    stepsBack = composableLambda.keyOffset,
                    startIndex = lambdaIndex,
                    composableLambda = composableLambda
                ).getOrElse { return Result.failure(it) }

                val handle = Handle(
                    Opcodes.H_GETSTATIC,
                    lambdaInsn.owner,
                    lambdaInsn.name,
                    lambdaInsn.desc,
                    false
                )

                return Result.success(
                    ComposableLambdaToken(
                        key = keyValue,
                        handle = handle,
                        isIndy = false,
                        instructions = listOf(composableLambdaInvoke)
                    )
                )
            }
            is VarInsnNode -> {
                // R8 can spill the lambda creation to a local variable and pass ALOAD here.
                // This only shows up in already minified code, which rarely keeps the
                // metadata needed for a useful mapping, so skip it instead of tracing back.
                return null
            }
            else -> {
                return tokenizerError("Failed parsing $composableLambda: unexpected opcode ${lambdaInsn.opcode}.")
            }
        }
    }

    private fun readKey(
        context: TokenizerContext,
        stepsBack: Int,
        startIndex: Int,
        composableLambda: ComposeIds.Lambdas,
    ): Result<Int> {
        val keyValue = context.previousInstruction(stepsBack, startIndex)?.intValueOrNull()
            ?: return tokenizerError("Failed parsing $composableLambda: expected key value")
        return Result.success(keyValue)
    }

    private fun capturesStartIndex(
        context: TokenizerContext,
        lambdaIndex: Int,
        desc: JvmDescriptor,
    ): Result<Int> {
        var cursor = lambdaIndex
        for (paramIndex in desc.parameters.lastIndex downTo 0) {
            cursor = previousCaptureStart(context, cursor, desc.parameters[paramIndex], paramIndex)
                .getOrElse { return Result.failure(it) }
        }
        return Result.success(cursor)
    }

    private fun previousCaptureStart(
        context: TokenizerContext,
        captureEndIndex: Int,
        paramType: String,
        paramIndex: Int,
    ): Result<Int> {
        val captureIndex = context.previousInstructionIndex(1, captureEndIndex)
            ?: return tokenizerError("Ran out of instructions while matching capture $paramIndex")
        val insn = context.instructions.get(captureIndex)

        // Kotlin generates `if (field) true else false` for boolean captures in suspend inline
        // functions, leaving a FrameNode or LabelNode right after ICONST_0/ICONST_1.
        if (paramType == "Z" && insn.isBooleanConst() && hasBranchTargetBetween(context, captureIndex, captureEndIndex)) {
            return findBooleanCaptureIload(context, captureIndex)
        }

        return when {
            insn is FieldInsnNode -> {
                if (insn.opcode == Opcodes.GETSTATIC) {
                    Result.success(captureIndex)
                } else {
                    // GETFIELD consumes a receiver pushed before it.
                    val receiverIndex = context.previousInstructionIndex(1, captureIndex)
                        ?: return tokenizerError("Ran out of instructions while matching capture $paramIndex")
                    Result.success(receiverIndex)
                }
            }
            insn is VarInsnNode || insn.isConstantPush() -> Result.success(captureIndex)
            else -> tokenizerError("Unexpected ${insn.opcode}")
        }
    }

    private fun hasBranchTargetBetween(context: TokenizerContext, fromIndex: Int, toIndex: Int): Boolean {
        for (i in fromIndex + 1 until toIndex) {
            val node = context.instructions.get(i)
            if (node is FrameNode || node is LabelNode) return true
        }
        return false
    }

    private fun findBooleanCaptureIload(context: TokenizerContext, startIndex: Int): Result<Int> {
        // Traverse back to the last iload instruction to continue analyzing captures.
        for (cursor in startIndex downTo 0) {
            if (context.instructions.get(cursor).opcode == Opcodes.ILOAD) {
                return Result.success(cursor)
            }
        }
        return tokenizerError("Could not find iload for boolean capture.")
    }
}

internal fun tokenizeBytecode(
    instructions: InsnList,
    isComposable: Boolean
): Result<List<BytecodeToken>> {
    val context = TokenizerContext(instructions)
    val tokens = mutableListOf<BytecodeToken>()

    val tokenizer = if (isComposable) GroupTokenizer else ComposableLambdaTokenizer
    while (true) {
        val nextResult = tokenizer.nextToken(context)
        val count = if (nextResult != null) {
            val nextToken = nextResult.getOrElse { return Result.failure(it) }
            tokens.add(nextToken)
            // Tokenizers match at the current instruction and record only it to advance by 1.
            nextToken.instructions.size
        } else {
            1 // Advance one instruction
        }
        if (!context.advance(count)) break
    }

    return Result.success(tokens)
}

// ASM constant-push opcodes form a contiguous range from ACONST_NULL (1) through LDC (18).
private fun AbstractInsnNode.isConstantPush(): Boolean =
    opcode in Opcodes.ACONST_NULL..Opcodes.LDC

private fun AbstractInsnNode.isBooleanConst(): Boolean =
    opcode == Opcodes.ICONST_0 || opcode == Opcodes.ICONST_1

private fun AbstractInsnNode.intValueOrNull(): Int? {
    if (this is LdcInsnNode) return this.cst as? Int
    return when (opcode) {
        Opcodes.ICONST_0 -> 0
        Opcodes.ICONST_1 -> 1
        Opcodes.ICONST_2 -> 2
        Opcodes.ICONST_3 -> 3
        Opcodes.ICONST_4 -> 4
        Opcodes.ICONST_5 -> 5
        Opcodes.ICONST_M1 -> -1
        Opcodes.BIPUSH -> (this as IntInsnNode).operand
        Opcodes.SIPUSH -> (this as IntInsnNode).operand
        else -> null
    }
}

private fun <T> tokenizerError(message: String) = Result.failure<T>(TokenizerError(message))
private class TokenizerError(message: String) : RuntimeException(message)