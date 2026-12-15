// RUN_PIPELINE_TILL: FRONTEND
// DIAGNOSTICS: -UNREACHABLE_CODE

// exhaustive
fun test1(n: Nothing) = when (n) { }
fun test2(n: Nothing?) = when (n) {
    null -> {}
}

// not exhaustive
fun test3(n: Nothing?) = <!NO_ELSE_IN_WHEN!>when<!> (n) {
}

// not exhaustive: a type parameter bounded by `Nothing` isn't treated as `Nothing`
fun <T : <!FINAL_UPPER_BOUND!>Nothing<!>> test4(n: T) = <!NO_ELSE_IN_WHEN!>when<!> (n) {
}
fun <T : Nothing?> test5(n: T & Any) = <!NO_ELSE_IN_WHEN!>when<!> (n) {
}
fun <T : <!FINAL_UPPER_BOUND!>Nothing<!>> test6(n: T) {
    val x = <!NO_ELSE_IN_WHEN!>when<!> (n) {
    }
}

/* GENERATED_FIR_TAGS: equalityExpression, functionDeclaration, nullableType, whenExpression, whenWithSubject */
