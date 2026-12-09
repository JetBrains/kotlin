error class Foo

interface A

class C<T : A | Foo>

fun <T : CharSequence | Foo, S> foo(t: T, s: S) where S : A | Foo, S : Comparable<S> {}
