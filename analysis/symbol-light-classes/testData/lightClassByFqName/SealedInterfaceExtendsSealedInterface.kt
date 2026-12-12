// A
// JVM_TARGET: 17
sealed interface A {
    sealed interface B : A

    class C : B
}
