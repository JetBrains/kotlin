// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +ContextSensitiveResolutionUsingExpectedType
enum class Color { RED, GREEN }
error class E1

fun <T> withoutE1(x: T | E1): T = null!!

fun <H : Color | E1> test(h: H, c: Color | E1) {
    // H & NonError?
    val x = withoutE1(h)
    if (x == <!UNRESOLVED_REFERENCE!>RED<!>) {}
    when (x) {
        <!UNRESOLVED_REFERENCE!>RED<!> -> {}
        <!UNRESOLVED_REFERENCE!>GREEN<!> -> {}
    }

    if (h is NonError) {
        if (h == <!UNRESOLVED_REFERENCE!>GREEN<!>) {}
    }

    // The rich error slice, a type parameter with a union bound and a union have no class to look for `RED` in
    if (h is RichError) {
        if (h == <!UNRESOLVED_REFERENCE!>RED<!>) {}
    }
    if (h == <!UNRESOLVED_REFERENCE!>RED<!>) {}
    if (c == <!UNRESOLVED_REFERENCE!>RED<!>) {}
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, enumDeclaration, enumEntry, equalityExpression,
functionDeclaration, ifExpression, intersectionType, isExpression, localProperty, nullableType, propertyDeclaration,
smartcast, typeConstraint, typeParameter, whenExpression, whenWithSubject */
