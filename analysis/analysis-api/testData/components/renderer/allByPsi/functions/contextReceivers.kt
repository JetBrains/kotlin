// ISSUE: KT-87288
class A
class B

context(A, B)
fun withContextReceivers() {}

context(A, b: B)
fun withMixedContextList() {}
