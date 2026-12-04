/*
 * Copyright 2010-2018 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.backend.js.utils

import org.jetbrains.kotlin.util.OperatorNameConventions

object OperatorNames {
    val UNARY_PLUS: org.jetbrains.kotlin.name.Name = OperatorNameConventions.UNARY_PLUS
    val UNARY_MINUS: org.jetbrains.kotlin.name.Name = OperatorNameConventions.UNARY_MINUS

    val ADD: org.jetbrains.kotlin.name.Name = OperatorNameConventions.PLUS
    val SUB: org.jetbrains.kotlin.name.Name = OperatorNameConventions.MINUS
    val MUL: org.jetbrains.kotlin.name.Name = OperatorNameConventions.TIMES
    val DIV: org.jetbrains.kotlin.name.Name = OperatorNameConventions.DIV
    val REM: org.jetbrains.kotlin.name.Name = OperatorNameConventions.REM

    val AND: org.jetbrains.kotlin.name.Name = OperatorNameConventions.AND
    val OR: org.jetbrains.kotlin.name.Name = OperatorNameConventions.OR
    val XOR: org.jetbrains.kotlin.name.Name = OperatorNameConventions.XOR
    val INV: org.jetbrains.kotlin.name.Name = OperatorNameConventions.INV

    val SHL: org.jetbrains.kotlin.name.Name = OperatorNameConventions.SHL
    val SHR: org.jetbrains.kotlin.name.Name = OperatorNameConventions.SHR
    val SHRU: org.jetbrains.kotlin.name.Name = OperatorNameConventions.USHR

    val NOT: org.jetbrains.kotlin.name.Name = OperatorNameConventions.NOT

    val INC: org.jetbrains.kotlin.name.Name = OperatorNameConventions.INC
    val DEC: org.jetbrains.kotlin.name.Name = OperatorNameConventions.DEC


    val BINARY: Set<org.jetbrains.kotlin.name.Name> = setOf(ADD, SUB, MUL, DIV, REM, AND, OR, XOR, SHL, SHR, SHRU)
    val UNARY: Set<org.jetbrains.kotlin.name.Name> = setOf(UNARY_PLUS, UNARY_MINUS, INV, NOT, INC, DEC)
    val ALL: Set<org.jetbrains.kotlin.name.Name> = BINARY + UNARY
}
