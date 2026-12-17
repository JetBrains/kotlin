// MODULE: main
// FILE: inheritors/Test.kt
package inheritors

interface A<out E> {
    /**
     * some text
     */
    val a: Int

    /**
     * some text
     */
    fun b(): E
}

open class C

abstract class B<out E> : C(), A<E> {
    override val a = 0
    abstract override fun b(): E
}
