// LL_FIR_DIVERGENCE
// `T2` is resolved before `TB2`, and the supertype graph of `T2` doesn't reach the union components in its type annotations,
// so the non-error component `TB2` isn't detected
// LL_FIR_DIVERGENCE
// RUN_PIPELINE_TILL: FRONTEND
error class E1

@Target(AnnotationTarget.TYPE)
annotation class Tag<T>

// `TB2` is declared later and used nowhere else, so the union in the type argument of `Tag` is resolved again during the SUPER_TYPES phase
typealias T2 = @Tag<<!NON_ERROR_COMPONENT_WRONG_POSITION_IN_UNION_TYPE, NON_ERROR_COMPONENT_WRONG_POSITION_IN_UNION_TYPE!>E1 | TB2<!>> Int | E1
typealias TB2 = String

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, nullableType, typeAliasDeclaration, typeParameter */
