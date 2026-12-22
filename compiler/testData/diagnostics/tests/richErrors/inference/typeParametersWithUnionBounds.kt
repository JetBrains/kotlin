// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
// DUMP_INFERENCE_LOGS: FIXATION

error class E1
error class E2
error class E3

class Res<out T, out E>

fun baz(x: E1 | E2) {}

fun <E : RichError> foo(x: E | E1 | E2): E = TODO()

fun <T> primary(x: T | E1 | E2): T = TODO()

fun <T : NonError?, E : RichError> split(x: T | E): Res<T, E> = TODO()

fun <E : RichError> stringOr(x: String | E | E1): E = TODO()

fun <T> listOr(x: List<T> | E1): T = TODO()

fun <T : NonError?> strip(x: T | E1): T = TODO()

fun <F : E1 | E2, G : E1 | E2 | E3> errorBounds(f: F, g: G) {
    baz(f)
    baz(<!ARGUMENT_TYPE_MISMATCH!>g<!>)

    // F <: Ev | E1 | E2
    foo(f)
    // G <: Ev | E1 | E2
    foo(g)

    primary(f)
    primary(g)

    split(f)
    split(g)

    stringOr(f)
    stringOr(g)
}

fun <H : String | E1, I : String | E3, J, K : RichError, L : CharSequence> mixedBounds(h: H, i: I, j: J, k: K, l: L) {
    primary(h)
    primary(i)
    primary(j)
    primary(k)
    primary(l)

    split(h)
    split(i)
    split(j)
    split(k)
    split(l)

    stringOr(h)
    stringOr(i)
    <!CANNOT_INFER_PARAMETER_TYPE!>stringOr<!>(<!ARGUMENT_TYPE_MISMATCH!>j<!>)
    stringOr(k)
    <!CANNOT_INFER_PARAMETER_TYPE!>stringOr<!>(<!ARGUMENT_TYPE_MISMATCH!>l<!>)
}

fun <M : List<String> | E1, N : List<Int> | E2, O : M> nestedBounds(m: M, n: N, o: O) {
    listOr(m)
    <!CANNOT_INFER_PARAMETER_TYPE!>listOr<!>(<!ARGUMENT_TYPE_MISMATCH!>n<!>)
    listOr(o)

    <!CANNOT_INFER_PARAMETER_TYPE!>foo<!>(<!ARGUMENT_TYPE_MISMATCH!>o<!>)
    primary(o)
}

fun <H : String | E1, I : String | E1 | E2> nonErrorBound(h: H, i: I, u: String | E1, e: E1?) {
    // H & NonError?
    strip(h)
    strip<String>(h)
    strip<String>(u)
    // `E2` is not covered by the parameter type
    <!CANNOT_INFER_PARAMETER_TYPE!>strip<!>(<!ARGUMENT_TYPE_MISMATCH!>i<!>)
    // Nothing?
    strip(e)
}

fun <F : E1 | E2, H : String | E1> nullable(f: F?, h: H?) {
    <!CANNOT_INFER_PARAMETER_TYPE!>foo<!>(<!ARGUMENT_TYPE_MISMATCH!>f<!>)
    primary(f)
    primary(h)
    split(h)
}

/* GENERATED_FIR_TAGS: classDeclaration, dnnType, functionDeclaration, nullableType, out, typeConstraint, typeParameter */
