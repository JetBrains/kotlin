// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error object E1
error object E2

fun <S> select(a: S, b: S): S = TODO()
fun <U> withoutE1(x: U | E1): U = TODO()
fun <R : RichError> richError(x: R): R = x
fun <T : NonError?, E : RichError> split(x: T | E, t: (T) -> Unit, e: (E) -> Unit) {}

// `null` is the only non-error of a type parameter with a nullable rich error bound, so it holds only rich errors when it's not null
fun <F : E1?, G : E1? | E2, H : F> test(f: F, g: G, h: H) {
    // U := F & NonError?
    withoutE1(f)
    // `F` might be `null`
    <!CANNOT_INFER_PARAMETER_TYPE!>richError<!>(<!ARGUMENT_TYPE_MISMATCH!>f<!>)

    if (f != null) {
        val a: E1 = f
        // U := Nothing
        withoutE1(f)
        // R := F & Any
        richError(f)
        // T := Nothing, E := F & Any
        <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>split<!>(<!ARGUMENT_TYPE_MISMATCH!>f<!>, <!CANNOT_INFER_PARAMETER_TYPE!>{}<!>, <!CANNOT_INFER_PARAMETER_TYPE!>{}<!>)
        // F & Any | E2
        select(f, E2)
    }

    if (g != null) {
        val a: E1 | E2 = <!INITIALIZER_TYPE_MISMATCH!>g<!>
        // U := G & Any
        withoutE1(g)
        // R := G & Any
        <!CANNOT_INFER_PARAMETER_TYPE!>richError<!>(<!ARGUMENT_TYPE_MISMATCH!>g<!>)
        // G & Any | E2
        select(g, E2)
    }

    if (h != null) {
        val a: E1 = h
        // U := Nothing
        withoutE1(h)
    }
}

// The bound of `J` is a union, and `null` is the only non-error of its first component
fun <I : E1?, J : I | E2> testUnionBound(j: J) {
    // `J` might be `null`
    <!CANNOT_INFER_PARAMETER_TYPE!>richError<!>(<!ARGUMENT_TYPE_MISMATCH!>j<!>)

    if (j != null) {
        val a: E1 | E2 = <!INITIALIZER_TYPE_MISMATCH!>j<!>
        // U := J & Any
        withoutE1(j)
        // R := J & Any
        <!CANNOT_INFER_PARAMETER_TYPE!>richError<!>(<!ARGUMENT_TYPE_MISMATCH!>j<!>)
    }
}

/* GENERATED_FIR_TAGS: dnnType, equalityExpression, functionDeclaration, functionalType, ifExpression, lambdaLiteral,
localProperty, nullableType, objectDeclaration, propertyDeclaration, smartcast, typeConstraint, typeParameter */
