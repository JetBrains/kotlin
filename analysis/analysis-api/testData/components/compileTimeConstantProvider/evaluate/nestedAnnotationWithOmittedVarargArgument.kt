// ISSUE: KT-92231
annotation class Inner(vararg val value: String)

annotation class Outer(val inner: Inner)

@Outer(<expr>Inner()</expr>)
class Foo
