// A
// JVM_TARGET: 17

sealed interface A {
    fun f()

    abstract class B : A
}
