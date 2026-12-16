// RUN_PIPELINE_TILL: FRONTEND
// RENDER_DIAGNOSTICS_FULL_TEXT
error class E1
error class E2

fun test(a: Number | E1) {
    if (a is (Comparable<*> | E2)) {
        val s: String = <!INITIALIZER_TYPE_MISMATCH!>a<!>
    }
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, ifExpression, intersectionType, isExpression,
localProperty, propertyDeclaration, smartcast */
