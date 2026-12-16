// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-91390
// LANGUAGE: +FullValueClasses

inline value class Inl(val x: Int)

value class FullExtendsInline(val y: Int) : <!FINAL_SUPERTYPE!>Inl<!>(1)

/* GENERATED_FIR_TAGS: classDeclaration, integerLiteral, primaryConstructor, propertyDeclaration */
