// RUN_PIPELINE_TILL: CODEGEN
// ISSUE: KT-92622
// WITH_STDLIB

fun interface F { fun run() }
fun foo(f: Int) {}

fun s1() { if (false) foo(::F) }

fun main() { println("ok") }

/* GENERATED_FIR_TAGS: functionDeclaration, ifExpression, interfaceDeclaration, stringLiteral */
