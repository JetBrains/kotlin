// A
// JVM_TARGET: 17
sealed class A {
    sealed class B : A()

    class C : B()
}
