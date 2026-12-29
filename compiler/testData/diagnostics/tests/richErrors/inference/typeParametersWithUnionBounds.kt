// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
// DUMP_INFERENCE_LOGS: FIXATION

error class E1
error class E2
error class E3

class Res<out TA, out EA>

fun baz(x: E1 | E2) {}

fun <EB : RichError> foo(x: EB | E1 | E2): EB = TODO()

fun <TC> primary(x: TC | E1 | E2): TC = TODO()

fun <TD : NonError?, ED : RichError> split(x: TD | ED): Res<TD, ED> = TODO()

fun <EE : RichError> stringOr(x: String | EE | E1): EE = TODO()

fun <TF> listOr(x: List<TF> | E1): TF = TODO()

fun <TG : NonError?> strip(x: TG | E1): TG = TODO()

fun <FH : E1 | E2, G : E1 | E2 | E3> errorBounds(f: FH, g: G) {
    baz(f)
    baz(<!ARGUMENT_TYPE_MISMATCH!>g<!>)

    // FH <: EBv | E1 | E2
    foo(f)
    // G <: EBv | E1 | E2
    foo(g)

    primary(f)
    primary(g)

    split(f)
    split(g)

    stringOr(f)
    stringOr(g)
}

fun <HI : String | E1, II : String | E3, J, K : RichError, L : CharSequence> mixedBounds(h: HI, i: II, j: J, k: K, l: L) {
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

fun <HJ : String | E1, IJ : String | E1 | E2> nonErrorBound(h: HJ, i: IJ, u: String | E1, e: E1?) {
    // HJ & NonError?
    strip(h)
    strip<String>(h)
    strip<String>(u)
    // `E2` is not covered by the parameter type
    <!CANNOT_INFER_PARAMETER_TYPE!>strip<!>(<!ARGUMENT_TYPE_MISMATCH!>i<!>)
    // Nothing?
    strip(e)
}

fun <FK : E1 | E2, HK : String | E1> nullable(f: FK?, h: HK?) {
    <!CANNOT_INFER_PARAMETER_TYPE!>foo<!>(<!ARGUMENT_TYPE_MISMATCH!>f<!>)
    primary(f)
    primary(h)
    split(h)
}

/* GENERATED_FIR_TAGS: classDeclaration, dnnType, functionDeclaration, nullableType, out, typeConstraint, typeParameter */
