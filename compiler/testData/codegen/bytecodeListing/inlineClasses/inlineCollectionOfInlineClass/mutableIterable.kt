// IGNORE_ANNOTATIONS

inline value class IT(val x: Int)

inline value class InlineMutableIterable(private val it: MutableIterable<IT>) : MutableIterable<IT> {
    override fun iterator(): MutableIterator<IT> = it.iterator()
}

