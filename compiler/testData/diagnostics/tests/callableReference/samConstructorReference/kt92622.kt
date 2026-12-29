// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92622
// WITH_STDLIB

fun interface F { fun run() }
fun foo(f: Int) {}

fun test() = foo(::<!INAPPLICABLE_CANDIDATE!>F<!>)

/* GENERATED_FIR_TAGS: functionDeclaration, interfaceDeclaration */
