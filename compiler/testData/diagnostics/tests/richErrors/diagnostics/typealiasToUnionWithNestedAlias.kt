// RUN_PIPELINE_TILL: CODEGEN
// FIR_DUMP
error class E1

typealias KA = String

// A type alias nested in a union, and the same type without a union
typealias M = Map<KA, Int> | E1
typealias N = Map<KA, Int>

/* GENERATED_FIR_TAGS: classDeclaration, typeAliasDeclaration */
