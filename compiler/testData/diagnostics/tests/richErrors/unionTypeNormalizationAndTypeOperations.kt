// RUN_PIPELINE_TILL: FRONTEND

error class E1
error class E2
error class E3

inline fun <K: E1 | E2, T, reified R, S: RichError, N: NonError> test(b: E1 | E2, k: K, c: List<Number> | E2) {
    if (b is (E2 | E3)) {
        val _ = { b is E2 }
        val _ = { b is <!CANNOT_CHECK_FOR_ERASED!>List<String><!> }
        val _ = { b is <!CANNOT_CHECK_FOR_ERASED!>(List<String> | S)<!> }
        val _ = { b is <!CANNOT_CHECK_FOR_ERASED!>T<!> }
        val _ = { b is R }
        val _ = { b is <!CANNOT_CHECK_FOR_ERASED!>(N | S)<!> }
        val _ = { <!USELESS_IS_CHECK!>b is RichError<!> }
    }

    if (k is (E2 | E3)) {
        val _ = { k as E2 }
        val _ = { k is <!CANNOT_CHECK_FOR_ERASED!>List<String><!> }
        val _ = { k is <!CANNOT_CHECK_FOR_ERASED!>(List<String> | S)<!> }
        val _ = { k is <!CANNOT_CHECK_FOR_ERASED!>T<!> }
        val _ = { k is R }
        val _ = { k is <!CANNOT_CHECK_FOR_ERASED!>(N | S)<!> }
        val _ = { k is RichError }
    }

    if (c is (E2 | E3)) {
        val _ = { c is E2 }
        val _ = { c is <!CANNOT_CHECK_FOR_ERASED!>List<String><!> }
        val _ = { c is <!CANNOT_CHECK_FOR_ERASED!>(List<String> | S)<!> }
        val _ = { c is <!CANNOT_CHECK_FOR_ERASED!>T<!> }
        val _ = { c is R }
        val _ = { c is <!CANNOT_CHECK_FOR_ERASED!>(N | S)<!> }
        val _ = { c is RichError }
    }

    val _ = { c is E2 }
    val _ = { c is <!CANNOT_CHECK_FOR_ERASED!>List<String><!> }
    val _ = { c is <!CANNOT_CHECK_FOR_ERASED!>(List<String> | S)<!> }
    val _ = { c is <!CANNOT_CHECK_FOR_ERASED!>T<!> }
    val _ = { c is R }
    val _ = { c is <!CANNOT_CHECK_FOR_ERASED!>(N | S)<!> }
    val _ = { c is RichError }
}

fun testGeneralSubtyping(a: E1 | E2) {
    if (a is (E2 | E3)) {
        val s: E2 = <!INITIALIZER_TYPE_MISMATCH!>a<!>
    }
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration */
