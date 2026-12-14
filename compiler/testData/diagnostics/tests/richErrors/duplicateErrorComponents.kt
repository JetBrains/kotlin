// RUN_PIPELINE_TILL: CODEGEN
// FIR_DUMP
error class E1 { val detail = "" }
error class E2

abstract class C {
    abstract fun make(): E1
    abstract fun makeOrInt(): Int | E1
}

fun inferred(x: C | E1) = x|.make()
fun use(x: C | E1) = inferred(x).detail

fun inferredOrInt(x: C | E1) = x|.<!MERGED_ERRORS_IN_SAFE_CALL!>makeOrInt()<!>
fun useOrInt(x: C | E1): Int | E1 = inferredOrInt(x)

interface Generic<T> {
    fun produceT() : T
}

// TODO(KT-89099) return type should be T, not T | E1
fun <T : CharSequence | E1> generic(t: Generic<T> | E1) = t|.produceT()

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, propertyDeclaration, safeCall, stringLiteral */
