// IGNORE_ANNOTATIONS

inline value class IT(val x: Int)

inline value class InlineMutableIterator(private val it: MutableIterator<IT>) : MutableIterator<IT> {
    override fun hasNext(): Boolean = it.hasNext()
    override fun next(): IT = it.next()
    override fun remove() { it.remove() }
}
