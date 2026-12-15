// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +ImprovedTypeParameterCapturing
// RENDER_DIAGNOSTICS_FULL_TEXT

class C<T> {
    inner class Inner
    typealias TA = <!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>
}

/* GENERATED_FIR_TAGS: classDeclaration, inner, nullableType, typeAliasDeclaration, typeParameter */
