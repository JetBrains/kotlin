error class Foo
error class Bar

typealias Errs = Foo | Bar
typealias Res<T> = List<T> | Foo
typealias SErrs = String | Errs

fun foo(a: Errs, b: Res<String>?, c: SErrs): Res<Int> = listOf(1)
