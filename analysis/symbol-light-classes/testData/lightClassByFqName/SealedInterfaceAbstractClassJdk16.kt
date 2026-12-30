// A
// JVM_TARGET: 16

sealed interface A {
    fun f()

    abstract class B : A
}
