// ISSUE: KT-70461, KT-91357
// LANGUAGE: +FullValueClasses

interface Value<out T> {
    val value: T

    // Below, `this` is smart cast to an intersection type, so `value` is an intersection override.
    fun sizeOfFull(): Int =
        when (this) {
            // The call of `<get-value>` has `type=kotlin.Any`, so an implicit cast to `List<Int>` is needed.
            is Full -> value.size
            else -> -1
        }

    fun sizeOfInline(): Int =
        when (this) {
            // The call of `<get-value>` has `type=kotlin.collections.List<kotlin.Int>`, so no implicit cast is needed.
            is Inline -> value.size
            else -> -1
        }
}

value class Full(override val value: List<Int>) : Value<List<Int>>

inline value class Inline(override val value: List<Int>) : Value<List<Int>>
