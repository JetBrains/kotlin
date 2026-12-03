// RUN_PIPELINE_TILL: CODEGEN
// FIR_DUMP
error class E1
error class E2

val a1: String | E1 | E1 = ""
val a2: String | E1 | E1 | E2 = ""
val a3: E1 | E1 = E1()
val a4: E1? | E1 = E1()
val a5: E1 | E1 | E2 = E1()
val a6: E1? | E1 | E2 = E1()

/* GENERATED_FIR_TAGS: classDeclaration, propertyDeclaration, stringLiteral */
