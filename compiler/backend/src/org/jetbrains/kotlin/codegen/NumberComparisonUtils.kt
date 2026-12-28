/*
 * Copyright 2000-2018 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.codegen

import org.jetbrains.org.objectweb.asm.Opcodes.*

object NumberComparisonUtils {
    val negatedOperations: Map<Int, Int> = hashMapOf<Int, Int>().apply {
        registerOperations(IFNE, IFEQ)
        registerOperations(IFLE, IFGT)
        registerOperations(IFLT, IFGE)
        registerOperations(IFGE, IFLT)
        registerOperations(IFGT, IFLE)
        registerOperations(IF_ACMPNE, IF_ACMPEQ)
        registerOperations(IFNULL, IFNONNULL)
    }

    private fun MutableMap<Int, Int>.registerOperations(op: Int, negatedOp: Int) {
        put(op, negatedOp)
        put(negatedOp, op)
    }
}
