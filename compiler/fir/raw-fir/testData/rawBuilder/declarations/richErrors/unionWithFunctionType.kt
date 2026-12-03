error class Foo

fun foo(
    a: (() -> Unit) | Foo,
    b: (suspend () -> Unit) | Foo,
    c: (String.(Int) -> Unit)? | Foo,
    d: () -> String | Foo,
    e: (String | Foo) -> Unit,
) {}
