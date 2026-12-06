// DUMP_IR_DIFFERENCE: JKLIB
// ^ JKlib tests compile against JDK 17 instead of the mock JDK.
// KT-64271

inline value class IT(val x: Int)

inline value class InlineMutableSet(private val ms: MutableSet<IT>) : MutableSet<IT> {
    override val size: Int get() = ms.size
    override fun contains(element: IT): Boolean = ms.contains(element)
    override fun containsAll(elements: Collection<IT>): Boolean = ms.containsAll(elements)
    override fun isEmpty(): Boolean = ms.isEmpty()
    override fun add(element: IT): Boolean = ms.add(element)
    override fun addAll(elements: Collection<IT>): Boolean = ms.addAll(elements)
    override fun clear() { ms.clear() }
    override fun iterator(): MutableIterator<IT> = ms.iterator()
    override fun remove(element: IT): Boolean = ms.remove(element)
    override fun removeAll(elements: Collection<IT>): Boolean = ms.removeAll(elements)
    override fun retainAll(elements: Collection<IT>): Boolean = ms.retainAll(elements)
}
