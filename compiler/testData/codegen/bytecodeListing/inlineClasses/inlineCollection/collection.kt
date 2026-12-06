// IGNORE_ANNOTATIONS

inline value class InlineCollection<T>(private val c: Collection<T>) : Collection<T> {
    override val size: Int get() = c.size
    override fun contains(element: T): Boolean = c.contains(element)
    override fun containsAll(elements: Collection<T>): Boolean = c.containsAll(elements)
    override fun isEmpty(): Boolean = c.isEmpty()
    override fun iterator(): Iterator<T> = c.iterator()
}

