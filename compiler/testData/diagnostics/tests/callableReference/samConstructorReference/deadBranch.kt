// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92622
// WITH_STDLIB

fun interface F { fun run() }
fun foo(f: Int) {}

fun s1() { if (false) <!OTHER_ERROR_WITH_REASON!>foo<!>(::<!OTHER_ERROR_WITH_REASON!>F<!>) }

fun main() { println("ok") }

/* GENERATED_FIR_TAGS: functionDeclaration, ifExpression, interfaceDeclaration, stringLiteral */
