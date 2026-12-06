// IGNORE_ANNOTATIONS

inline value class IT(val x: Int)

inline value class InlineIterable(private val it: Iterable<IT>) : Iterable<IT> {
    override fun iterator(): Iterator<IT> = it.iterator()
}
