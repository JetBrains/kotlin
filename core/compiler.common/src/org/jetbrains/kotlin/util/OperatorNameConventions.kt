/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.util

import org.jetbrains.kotlin.name.Name

/**
 * Should be consistent with [org.jetbrains.kotlin.types.expressions.OperatorConventions]
 */
object OperatorNameConventions {
    @JvmField val GET_VALUE: Name = Name.identifier("getValue")
    @JvmField val SET_VALUE: Name = Name.identifier("setValue")
    @JvmField val PROVIDE_DELEGATE: Name = Name.identifier("provideDelegate")

    @JvmField val EQUALS: Name = Name.identifier("equals")
    @JvmField val HASH_CODE: Name = Name.identifier("hashCode")
    @JvmField val COMPARE_TO: Name = Name.identifier("compareTo")
    @JvmField val CONTAINS: Name = Name.identifier("contains")
    @JvmField val INVOKE: Name = Name.identifier("invoke")
    @JvmField val ITERATOR: Name = Name.identifier("iterator")
    @JvmField val GET: Name = Name.identifier("get")
    @JvmField val SET: Name = Name.identifier("set")
    @JvmField val NEXT: Name = Name.identifier("next")
    @JvmField val HAS_NEXT: Name = Name.identifier("hasNext")
    @JvmField val OF: Name = Name.identifier("of")

    @JvmField val TO_STRING: Name = Name.identifier("toString")

    @JvmField val COMPONENT_REGEX = Regex("component\\d+")

    @JvmField val AND: Name = Name.identifier("and")
    @JvmField val OR: Name = Name.identifier("or")
    @JvmField val XOR: Name = Name.identifier("xor")
    @JvmField val INV: Name = Name.identifier("inv")

    @JvmField val SHL: Name = Name.identifier("shl")
    @JvmField val SHR: Name = Name.identifier("shr")
    @JvmField val USHR: Name = Name.identifier("ushr")

    @JvmField val INC: Name = Name.identifier("inc")
    @JvmField val DEC: Name = Name.identifier("dec")
    @JvmField val PLUS: Name = Name.identifier("plus")
    @JvmField val MINUS: Name = Name.identifier("minus")
    @JvmField val NOT: Name = Name.identifier("not")

    @JvmField val UNARY_MINUS: Name = Name.identifier("unaryMinus")
    @JvmField val UNARY_PLUS: Name = Name.identifier("unaryPlus")

    @JvmField val TIMES: Name = Name.identifier("times")
    @JvmField val DIV: Name = Name.identifier("div")
    @JvmField val REM: Name = Name.identifier("rem")
    @JvmField val RANGE_TO: Name = Name.identifier("rangeTo")
    @JvmField val RANGE_UNTIL: Name = Name.identifier("rangeUntil")

    @JvmField val TIMES_ASSIGN: Name = Name.identifier("timesAssign")
    @JvmField val DIV_ASSIGN: Name = Name.identifier("divAssign")
    @JvmField val REM_ASSIGN: Name = Name.identifier("remAssign")
    @JvmField val PLUS_ASSIGN: Name = Name.identifier("plusAssign")
    @JvmField val MINUS_ASSIGN: Name = Name.identifier("minusAssign")

    @JvmField val TO_DOUBLE: Name = Name.identifier("toDouble")
    @JvmField val TO_FLOAT: Name = Name.identifier("toFloat")
    @JvmField val TO_LONG: Name = Name.identifier("toLong")
    @JvmField val TO_INT: Name = Name.identifier("toInt")
    @JvmField val TO_CHAR: Name = Name.identifier("toChar")
    @JvmField val TO_SHORT: Name = Name.identifier("toShort")
    @JvmField val TO_BYTE: Name = Name.identifier("toByte")
    @JvmField val TO_ULONG: Name = Name.identifier("toULong")
    @JvmField val TO_UINT: Name = Name.identifier("toUInt")
    @JvmField val TO_USHORT: Name = Name.identifier("toUShort")
    @JvmField val TO_UBYTE: Name = Name.identifier("toUByte")

    // If you add new unary, binary or assignment operators, add it to OperatorConventions as well

    @JvmField
    val UNARY_OPERATION_NAMES: Set<Name> = setOf(INC, DEC, UNARY_PLUS, UNARY_MINUS, NOT, INV)

    @JvmField
    val SIMPLE_UNARY_OPERATION_NAMES: Set<Name> = setOf(UNARY_PLUS, UNARY_MINUS, NOT, INV)

    @JvmField
    val BINARY_OPERATION_NAMES: Set<Name> = setOf(TIMES, PLUS, MINUS, DIV, REM, RANGE_TO, RANGE_UNTIL)

    @JvmField
    val SIMPLE_BINARY_OPERATION_NAMES: Set<Name> = setOf(TIMES, PLUS, MINUS, DIV, REM)

    @JvmField
    val BITWISE_OPERATION_NAMES: Set<Name> = setOf(AND, OR, XOR, INV, SHL, SHR, USHR)

    @JvmField
    val SIMPLE_BITWISE_OPERATION_NAMES: Set<Name> = setOf(AND, OR, XOR, SHL, SHR, USHR)

    @JvmField
    val ALL_BINARY_OPERATION_NAMES: Set<Name> = BINARY_OPERATION_NAMES + BITWISE_OPERATION_NAMES + setOf(EQUALS, CONTAINS, COMPARE_TO)

    @JvmField
    val ASSIGNMENT_OPERATIONS: Set<Name> = setOf(TIMES_ASSIGN, DIV_ASSIGN, REM_ASSIGN, PLUS_ASSIGN, MINUS_ASSIGN)

    @JvmField
    val DELEGATED_PROPERTY_OPERATORS: Set<Name> = setOf(GET_VALUE, SET_VALUE, PROVIDE_DELEGATE)

    @JvmField
    val STATEMENT_LIKE_OPERATORS: Set<Name> = setOf(SET) + ASSIGNMENT_OPERATIONS

    @JvmField
    val NUMBER_CONVERSIONS: Set<Name> = setOf(TO_DOUBLE, TO_FLOAT, TO_LONG, TO_INT, TO_SHORT, TO_BYTE, TO_CHAR)

    @JvmField
    val UNSIGNED_CONVERSIONS: Set<Name> = setOf(TO_ULONG, TO_UINT, TO_USHORT, TO_UBYTE)

    val TOKENS_BY_OPERATOR_NAME: Map<Name, String> = mapOf(
        INC to "++",
        DEC to "--",
        UNARY_PLUS to "+",
        UNARY_MINUS to "-",
        NOT to "!",
        TIMES to "*",
        PLUS to "+",
        MINUS to "-",
        DIV to "/",
        REM to "%",
        RANGE_TO to "..",
        RANGE_UNTIL to "..<",
    )

    fun isComponentN(name: Name): Boolean {
        val identifier = name.identifierOrNullIfSpecial ?: return false
        return COMPONENT_REGEX.matches(identifier)
    }
}
