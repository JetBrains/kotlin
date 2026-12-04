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

fun <F : E1 | E2, G : E1 | E2 | E3> errorBounds(f: F, g: G) {
    baz(<!ARGUMENT_TYPE_MISMATCH!>f<!>)
    baz(<!ARGUMENT_TYPE_MISMATCH!>g<!>)

    // F <: Ev | E1 | E2
    <!CANNOT_INFER_PARAMETER_TYPE!>foo<!>(<!ARGUMENT_TYPE_MISMATCH!>f<!>)
    // G <: Ev | E1 | E2
    <!CANNOT_INFER_PARAMETER_TYPE!>foo<!>(<!ARGUMENT_TYPE_MISMATCH!>g<!>)

    primary(f)
    primary(g)

    <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>split<!>(<!ARGUMENT_TYPE_MISMATCH!>f<!>)
    <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>split<!>(<!ARGUMENT_TYPE_MISMATCH!>g<!>)

    <!CANNOT_INFER_PARAMETER_TYPE!>stringOr<!>(<!ARGUMENT_TYPE_MISMATCH!>f<!>)
    <!CANNOT_INFER_PARAMETER_TYPE!>stringOr<!>(<!ARGUMENT_TYPE_MISMATCH!>g<!>)
}

fun <H : String | E1, I : String | E3, J, K : RichError, L : CharSequence> mixedBounds(h: H, i: I, j: J, k: K, l: L) {
    primary(h)
    primary(i)
    primary(j)
    primary(k)
    primary(l)

    <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>split<!>(<!ARGUMENT_TYPE_MISMATCH!>h<!>)
    <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>split<!>(<!ARGUMENT_TYPE_MISMATCH!>i<!>)
    <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>split<!>(<!ARGUMENT_TYPE_MISMATCH!>j<!>)
    split(k)
    split(l)

    <!CANNOT_INFER_PARAMETER_TYPE!>stringOr<!>(<!ARGUMENT_TYPE_MISMATCH!>h<!>)
    <!CANNOT_INFER_PARAMETER_TYPE!>stringOr<!>(<!ARGUMENT_TYPE_MISMATCH!>i<!>)
    <!CANNOT_INFER_PARAMETER_TYPE!>stringOr<!>(<!ARGUMENT_TYPE_MISMATCH!>j<!>)
    stringOr(k)
    <!CANNOT_INFER_PARAMETER_TYPE!>stringOr<!>(<!ARGUMENT_TYPE_MISMATCH!>l<!>)
}

fun <M : List<String> | E1, N : List<Int> | E2, O : M> nestedBounds(m: M, n: N, o: O) {
    <!CANNOT_INFER_PARAMETER_TYPE!>listOr<!>(<!ARGUMENT_TYPE_MISMATCH!>m<!>)
    <!CANNOT_INFER_PARAMETER_TYPE!>listOr<!>(<!ARGUMENT_TYPE_MISMATCH!>n<!>)
    <!CANNOT_INFER_PARAMETER_TYPE!>listOr<!>(<!ARGUMENT_TYPE_MISMATCH!>o<!>)

    <!CANNOT_INFER_PARAMETER_TYPE!>foo<!>(<!ARGUMENT_TYPE_MISMATCH!>o<!>)
    primary(o)
}

fun <F : E1 | E2, H : String | E1> nullable(f: F?, h: H?) {
    <!CANNOT_INFER_PARAMETER_TYPE!>foo<!>(<!ARGUMENT_TYPE_MISMATCH!>f<!>)
    primary(f)
    primary(h)
    <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>split<!>(<!ARGUMENT_TYPE_MISMATCH!>h<!>)
}

/* GENERATED_FIR_TAGS: classDeclaration, dnnType, functionDeclaration, nullableType, out, typeConstraint, typeParameter */
