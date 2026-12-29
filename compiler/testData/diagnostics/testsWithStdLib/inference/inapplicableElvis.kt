// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92622
// WITH_STDLIB

class Foo

fun test1(foo: Foo, p: Pair<Foo, Foo>?): Pair<Foo, Foo> {
    return p ?: (foo.<!UNRESOLVED_REFERENCE!>bar<!>() <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>to<!> foo)
}

fun test2(foo: Foo): Pair<Foo, Foo> {
    return (foo.<!UNRESOLVED_REFERENCE!>bar<!>() <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>to<!> foo) ?: (foo to foo)
}

fun test3(foo: Foo, p: Pair<Foo, Foo>?) {
    val x: Pair<Foo, Foo> = p ?: (foo.<!UNRESOLVED_REFERENCE!>bar<!>() <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>to<!> foo)
}

fun test4(foo: Foo, p: Pair<Foo, Foo>?): Pair<Foo, Foo> {
    return p ?: foo.<!UNRESOLVED_REFERENCE!>bar<!>() <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>to<!> foo
}

fun Number.f() {}

fun test5() = buildList {
    add(30)
    <!ARGUMENT_TYPE_MISMATCH!>this<!>.<!UNRESOLVED_REFERENCE_WRONG_RECEIVER!>f<!>()
    val y = <!ARGUMENT_TYPE_MISMATCH!>get(<!ARGUMENT_TYPE_MISMATCH!>0<!>)<!> ?: <!ARGUMENT_TYPE_MISMATCH!>1<!>
}

fun test6(s: String?) = buildList {
    add(30)
    <!ARGUMENT_TYPE_MISMATCH!>this<!>.<!UNRESOLVED_REFERENCE_WRONG_RECEIVER!>f<!>()
    val y: Any = <!ARGUMENT_TYPE_MISMATCH!>s<!> ?: <!ARGUMENT_TYPE_MISMATCH!>get(<!ARGUMENT_TYPE_MISMATCH!>0<!>)<!>
}

enum class E { A, B }

fun take(p: Pair<Foo, Foo>) {}

fun test7(foo: Foo, p: Pair<Foo, Foo>?) {
    val x = p ?: (foo.<!UNRESOLVED_REFERENCE!>bar<!>() <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>to<!> foo)
}

fun test8(foo: Foo) {
    val x = (foo.<!UNRESOLVED_REFERENCE!>bar<!>() <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>to<!> foo) ?: (foo to foo)
}

fun test9(foo: Foo, p: Pair<Foo, Foo>?, enum: E): Pair<Foo, Foo> {
    return when (enum) {
        E.A -> p ?: (foo.<!UNRESOLVED_REFERENCE!>bar<!>() <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>to<!> foo)
        E.B -> foo to foo
    }
}

fun test10(foo: Foo, p: Pair<Foo, Foo>?, c: Boolean): Pair<Foo, Foo> {
    return if (c) p ?: (foo.<!UNRESOLVED_REFERENCE!>bar<!>() <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>to<!> foo) else foo to foo
}

fun test11(foo: Foo, p: Pair<Foo, Foo>?) {
    <!INAPPLICABLE_CANDIDATE!>take<!>(p ?: (foo.<!UNRESOLVED_REFERENCE!>bar<!>() <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>to<!> foo))
}

/* GENERATED_FIR_TAGS: classDeclaration, elvisExpression, functionDeclaration, localProperty, nullableType,
propertyDeclaration */
