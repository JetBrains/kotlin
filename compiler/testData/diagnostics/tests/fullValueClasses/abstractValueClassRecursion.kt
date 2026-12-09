// RUN_PIPELINE_TILL: CODEGEN
// LANGUAGE: +FullValueClasses
// WITH_STDLIB

abstract value class SelfAbstract(x: SelfAbstract)

sealed value class SelfSealed(x: SelfSealed)

abstract value class ViaFinal(x: Final)

value class Final(val a: ViaFinal, val i: Int)

value class Recursive(val r: Recursive, val i: Int)

/* GENERATED_FIR_TAGS: classDeclaration, primaryConstructor, propertyDeclaration, sealed, value */
