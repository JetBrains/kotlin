// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92622
// WITH_STDLIB

class Foo

fun Number.f() {}

fun <T> materialize(): T = null!!

fun test1(foo: Foo, x: Any): Boolean {
    return x == (foo.<!UNRESOLVED_REFERENCE!>bar<!>() <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>to<!> foo)
}

fun test2(foo: Foo): Boolean {
    return (foo.<!UNRESOLVED_REFERENCE!>bar<!>() <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>to<!> foo) == (foo to foo)
}

fun test3(foo: Foo) = buildList {
    add(30)
    <!ARGUMENT_TYPE_MISMATCH!>this<!>.<!UNRESOLVED_REFERENCE_WRONG_RECEIVER!>f<!>()
    if (<!EQUALITY_NOT_APPLICABLE!><!ARGUMENT_TYPE_MISMATCH!>get(<!ARGUMENT_TYPE_MISMATCH!>0<!>)<!> == (<!ARGUMENT_TYPE_MISMATCH!>foo.<!UNRESOLVED_REFERENCE!>bar<!>() <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>to<!> foo<!>)<!>) <!ARGUMENT_TYPE_MISMATCH!>{}<!>
}

fun test4(s: String) = buildList {
    add(30)
    <!ARGUMENT_TYPE_MISMATCH!>this<!>.<!UNRESOLVED_REFERENCE_WRONG_RECEIVER!>f<!>()
    if (s == materialize()) <!ARGUMENT_TYPE_MISMATCH!>{}<!>
}

fun test5() = buildList {
    add(30)
    <!ARGUMENT_TYPE_MISMATCH!>this<!>.<!UNRESOLVED_REFERENCE_WRONG_RECEIVER!>f<!>()
    if (<!EQUALITY_NOT_APPLICABLE!>get(<!ARGUMENT_TYPE_MISMATCH!>0<!>) == ""<!>) <!ARGUMENT_TYPE_MISMATCH!>{}<!>
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, equalityExpression, funWithExtensionReceiver,
functionDeclaration, ifExpression, integerLiteral, lambdaLiteral, nullableType, stringLiteral, thisExpression,
typeParameter */
