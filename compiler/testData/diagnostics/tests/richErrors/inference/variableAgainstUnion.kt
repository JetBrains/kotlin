// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
// DUMP_INFERENCE_LOGS: FIXATION
// FILE: J.java
public class J {
    public static <TA> TA id(TA t) { return t; }
    public static <TB> TB materialize() { return null; }
}

// FILE: main.kt
error class E1

fun take(x: String | E1) {}
fun takeString(x: String) {}
fun <U> arrayOfOut(): Array<out U> = null!!
fun takeArray(a: Array<out String | E1>) {}

fun flexibleVariable(u: String | E1) {
    // `TAv! <: String | E1` is an upper constraint of `TAv` with a flexible type, as it is for a non-union parameter.
    // The same for `TBv`
    take(J.id(u))
    take(<!ARGUMENT_TYPE_MISMATCH!>J.<!CANNOT_INFER_PARAMETER_TYPE!>materialize<!>()<!>)
    takeString(J.materialize())
}

fun capturedVariable() {
    // `Captured(out Uv) <: String | E1` is an upper constraint of `Uv`
    takeArray(<!ARGUMENT_TYPE_MISMATCH!><!CANNOT_INFER_PARAMETER_TYPE!>arrayOfOut<!>()<!>)
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, flexibleType, functionDeclaration, javaFunction, nullableType,
outProjection, typeParameter */
