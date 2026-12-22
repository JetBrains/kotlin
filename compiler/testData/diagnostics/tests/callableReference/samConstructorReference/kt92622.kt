// RUN_PIPELINE_TILL: FIR2IR
// ISSUE: KT-92622
// WITH_STDLIB
// The frontend reports nothing, and the JVM backend crashes: "Unexpected IR element found during code generation".

fun interface F { fun run() }
fun foo(f: Int) {}

fun test() = foo(::F)

/* GENERATED_FIR_TAGS: functionDeclaration, interfaceDeclaration */
