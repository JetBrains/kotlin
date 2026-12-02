// ISSUE: KT-92231
annotation class Inner(vararg val value: String)

annotation class Outer(val inner: Inner = <expr>Inner()</expr>)
