// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92622
// WITH_STDLIB
// The frontend reports nothing, and the JVM backend crashes: "Unexpected IR element found during code generation".

fun interface F { fun run() }
fun foo(f: Int) {}

fun test() = <!OTHER_ERROR_WITH_REASON!>foo<!>(::<!OTHER_ERROR_WITH_REASON!>F<!>)

/* GENERATED_FIR_TAGS: functionDeclaration, interfaceDeclaration */
