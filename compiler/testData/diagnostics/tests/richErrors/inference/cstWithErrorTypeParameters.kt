// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP

error class E1
error class E2
error class E3

fun <T> select(vararg x: T): T = TODO()

// TODO: review (the comments below describe the types that should be inferred)
fun <FA : E1 | E2, HA : FA | E3> dependentErrorBounds(f: FA, h: HA, e1: E1, e2: E2, e3: E3) {
    // E3 | E1 | E2
    val a = select(f, e1, e2, e3, h)

    // E3 | E2 | E1
    val b = select(h, e3, f, e2, e1)

    // E1 | E2 | E3
    val c = select(h, e1, e2, e3)

    // E1 | E2
    val d = select(f, e1, e2)

    // FA | E1
    val e = select(f, e1)

    // HA | E3
    val g = select(h, e3)

    // FA | E3
    val i = select(f, h)
    val i1: FA | E3 = <!INITIALIZER_TYPE_MISMATCH!>select<!>(f, h)

    // FA | E3
    val j = select(f, h, e3)
}

fun <FB : E1?, GB : E1?> nullableErrorBounds(f: FB, g: GB, e1: E1, e2: E2) {
    // E1?
    val a = select(f, g)

    // FB | E1
    val b = select(f, e1)

    // FB | E2
    val c = select(f, e2)

    if (f != null && g != null) {
        // E1: `null` is the only non-error of `FB` and `GB`
        val d = select(f, g)
        val d1 = select(g, f)
    }
}

// The cyclic bound of `FC` is replaced with an error type, so `FC` is taken for a type without rich errors
fun <<!CYCLIC_GENERIC_UPPER_BOUND!>FC : GC<!>, <!CYCLIC_GENERIC_UPPER_BOUND!>GC : FC<!>, HC : E1 | E2> cyclicBounds(f: FC, g: GC, h: HC, e1: E1) {
    // FC | E1
    val a = select(f, e1)

    // FC | E1
    val b = select(f, g, e1)

    // FC | HC
    val c = select(f, h)
}

/* GENERATED_FIR_TAGS: andExpression, classDeclaration, dnnType, equalityExpression, functionDeclaration, ifExpression,
localProperty, nullableType, propertyDeclaration, smartcast, typeConstraint, typeParameter, vararg */
