// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP

error class E1
error class E2
error class E3

fun <T> select(vararg x: T): T = TODO()

// TODO: review (the comments below describe the types that should be inferred)
fun <F : E1 | E2, H : F | E3> dependentErrorBounds(f: F, h: H, e1: E1, e2: E2, e3: E3) {
    // E3 | E1 | E2
    val a = select(f, e1, e2, e3, h)

    // E3 | E2 | E1
    val b = select(h, e3, f, e2, e1)

    // E1 | E2 | E3
    val c = select(h, e1, e2, e3)

    // E1 | E2
    val d = select(f, e1, e2)

    // F | E1
    val e = select(f, e1)

    // H | E3
    val g = select(h, e3)

    // F | E3
    val i = select(f, h)
    val i1: F | E3 = <!INITIALIZER_TYPE_MISMATCH!>select<!>(f, h)

    // F | E3
    val j = select(f, h, e3)
}

fun <F : E1?, G : E1?> nullableErrorBounds(f: F, g: G, e1: E1, e2: E2) {
    // E1?
    val a = select(f, g)

    // F | E1
    val b = select(f, e1)

    // F | E2
    val c = select(f, e2)

    if (f != null && g != null) {
        // E1, but it's F & Any | E1 for now: `F & Any` is not taken for a type with rich errors only, as the bound of `F` is nullable
        val d = select(f, g)
    }
}

// The cyclic bound of `F` is replaced with an error type, so `F` is taken for a type without rich errors
fun <<!CYCLIC_GENERIC_UPPER_BOUND!>F : G<!>, <!CYCLIC_GENERIC_UPPER_BOUND!>G : F<!>, H : E1 | E2> cyclicBounds(f: F, g: G, h: H, e1: E1) {
    // F | E1
    val a = select(f, e1)

    // F | E1
    val b = select(f, g, e1)

    // F | H
    val c = select(f, h)
}

/* GENERATED_FIR_TAGS: andExpression, classDeclaration, dnnType, equalityExpression, functionDeclaration, ifExpression,
localProperty, nullableType, propertyDeclaration, smartcast, typeConstraint, typeParameter, vararg */
