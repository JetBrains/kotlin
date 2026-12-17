// MODULE: main
// FILE: inheritors/Test.kt
package inheritors

interface Collection2<out E> {
    /**
     * Returns `true` if the collection is empty (contains no elements), `false` otherwise.
     */
    fun isEmpty(): Boolean

    /**
     * Checks if the specified element is contained in this collection.
     */
    operator fun contains(element: @UnsafeVariance E): Boolean
}

interface MutableCollection2<E> : Collection2<E>

interface List2<out E> : Collection2<E> {
    override fun isEmpty(): Boolean
    override fun contains(element: @UnsafeVariance E): Boolean
}

interface MutableList2<E> : List2<E>, MutableCollection2<E>

abstract class AbstractMutableList2<E> protected constructor() : MutableList2<E> {
    override fun isEmpty(): Boolean = true
    override fun contains(element: E): Boolean = false
}

class ArrayDeque2<E> : AbstractMutableList2<E>() {
    override fun isEmpty(): Boolean = true
    override fun contains(element: E): Boolean = false
}
