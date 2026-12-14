// RUN_PIPELINE_TILL: FRONTEND
// FILE: a.kt
error class E1

@Target(AnnotationTarget.TYPE)
annotation class Tag<T>

// The expansion has a union only in the type argument of a type annotation, and `TB2` is declared in a later file
typealias T3 = @Tag<<!NON_ERROR_COMPONENT_WRONG_POSITION_IN_UNION_TYPE, NON_ERROR_COMPONENT_WRONG_POSITION_IN_UNION_TYPE!>E1 | TB2<!>> Int

class Two<out A, out B>

// The same type comes first without the type annotation, and `TB4` is declared in a later file and used nowhere else
typealias T4 = Two<Int, @Tag<<!NON_ERROR_COMPONENT_WRONG_POSITION_IN_UNION_TYPE, NON_ERROR_COMPONENT_WRONG_POSITION_IN_UNION_TYPE!>E1 | TB4<!>> Int>

// FILE: b.kt
typealias TB2 = String
typealias TB4 = String

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, nullableType, typeAliasDeclaration, typeParameter */
