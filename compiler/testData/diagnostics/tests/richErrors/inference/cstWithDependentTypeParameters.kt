// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP

error class E1
error class E2
error class E3

fun <T> select(a: T, b: T): T = TODO()

// TODO: review (the comments below describe the types that should be inferred)
fun <F : CharSequence | E1, G : F, H : F | E2, I : H, J : F? | E3, K : RichError, P : CharSequence | E1> dependentBounds(
    f: F, g: G, h: H, i: I, j: J, k: K, p: P, e2: E2, e3: E3,
) {
    // F
    val a = select(f, g)

    // F | E2
    val b = select(f, h)

    // F | E2
    val c = select(f, i)

    // H | E2
    val d = select(h, e2)

    // H | E3
    val e = select(h, e3)

    // F | E2
    val l = select(g, h)

    // F | E2
    val m = select(g, i)

    // F? | E3
    val n = select(g, j)

    // F? | E2 | E3
    val o = select(h, j)

    // H | RichError
    val q = select(h, k)

    // CharSequence | E1
    val r = <!TYPE_MISMATCH!>select(g, p)<!>

    // F | E2 | E3
    val s = select(select(g, h), e3)
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, localProperty, nullableType, propertyDeclaration,
typeConstraint, typeParameter */
