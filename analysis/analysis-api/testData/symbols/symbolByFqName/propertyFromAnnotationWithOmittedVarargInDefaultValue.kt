// ISSUE: KT-92231
// callable: /Outer.inner
annotation class Inner(vararg val value: String)

annotation class Outer(val inner: Inner = Inner())
