// IGNORE_ANNOTATIONS

inline value class IT(val x: Int)

inline value class InlineIterator(private val it: Iterator<IT>) : Iterator<IT> {
    override fun hasNext(): Boolean = it.hasNext()
    override fun next(): IT = it.next()
}
