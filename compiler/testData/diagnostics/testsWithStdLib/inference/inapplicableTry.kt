// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92622

class Foo
enum class E { A, B }

fun test1(foo: Foo): Pair<Foo, Foo> {
    return try { foo.<!UNRESOLVED_REFERENCE!>bar<!>() <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>to<!> foo } catch (e: Exception) { foo to foo }
}

fun test2(foo: Foo): Pair<Foo, Foo> {
    return try { foo to foo } catch (e: Exception) { foo.<!UNRESOLVED_REFERENCE!>bar<!>() <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>to<!> foo }
}

fun test3(foo: Foo): Pair<Foo, Foo> {
    return try { foo.<!UNRESOLVED_REFERENCE!>bar<!>() <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>to<!> foo } finally {}
}

fun test4(foo: Foo, enum: E): Pair<Foo, Foo> {
    return try {
        when (enum) {
            E.A -> foo to foo
            E.B -> foo.<!UNRESOLVED_REFERENCE!>bar<!>() <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>to<!> foo
        }
    } catch (e: Exception) {
        foo to foo
    }
}

fun test5(foo: Foo) {
    val p: Pair<Foo, Foo> = try { foo.<!UNRESOLVED_REFERENCE!>bar<!>() <!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE!>to<!> foo } catch (e: Exception) { foo to foo }
}

/* GENERATED_FIR_TAGS: classDeclaration, enumDeclaration, enumEntry, equalityExpression, functionDeclaration,
localProperty, propertyDeclaration, smartcast, tryExpression, whenExpression, whenWithSubject */
