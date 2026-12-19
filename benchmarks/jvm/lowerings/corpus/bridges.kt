package corpus

// Bridges: generic overrides, covariant returns, special bridges of collections, stubs for fake overrides,
// classes inside classes and functions (the lowering goes through inner classes first), and overrides across files.

interface Source<T> {
    fun next(): T
    fun accept(value: T, other: T = value): Boolean
    val current: T
    var slot: T
}

open class StringSource : Source<String> {
    override fun next(): String = "s"
    override fun accept(value: String, other: String): Boolean = value == other
    override val current: String get() = "c"
    override var slot: String = ""
}

class CovariantSource : StringSource() {
    override fun next(): String = "t"

    inner class Inner : Source<Int> {
        override fun next(): Int = 1
        override fun accept(value: Int, other: Int): Boolean = value < other
        override val current: Int get() = 2
        override var slot: Int = 3
    }

    fun local(): Source<Long> {
        class Local : Source<Long> {
            override fun next(): Long = 1L
            override fun accept(value: Long, other: Long): Boolean = true
            override val current: Long get() = 2L
            override var slot: Long = 3L

            fun nested(): Comparable<Local> = object : Comparable<Local> {
                override fun compareTo(other: Local): Int = 0
            }
        }
        return Local()
    }
}

abstract class Shape<out R : Number> {
    abstract fun area(): R
    open fun scaled(by: Int): Shape<R> = this
}

class Square : Shape<Int>() {
    override fun area(): Int = 4
    override fun scaled(by: Int): Square = this
}

interface WithChar<T : Char> {
    fun c(): T
}

class CharImpl : WithChar<Char> {
    override fun c(): Char = 'c'
}

class Ints(private val items: MutableList<Int>) : MutableCollection<Int> {
    override val size: Int get() = items.size
    override fun contains(element: Int): Boolean = element in items
    override fun containsAll(elements: Collection<Int>): Boolean = items.containsAll(elements)
    override fun isEmpty(): Boolean = items.isEmpty()
    override fun add(element: Int): Boolean = items.add(element)
    override fun addAll(elements: Collection<Int>): Boolean = items.addAll(elements)
    override fun clear() = items.clear()
    override fun iterator(): MutableIterator<Int> = items.iterator()
    override fun remove(element: Int): Boolean = items.remove(element)
    override fun removeAll(elements: Collection<Int>): Boolean = items.removeAll(elements)
    override fun retainAll(elements: Collection<Int>): Boolean = items.retainAll(elements)
}

class IntList(private val items: MutableList<Int>) : AbstractMutableList<Int>() {
    override val size: Int get() = items.size
    override fun get(index: Int): Int = items[index]
    override fun set(index: Int, element: Int): Int = items.set(index, element)
    override fun add(index: Int, element: Int) = items.add(index, element)
    override fun removeAt(index: Int): Int = items.removeAt(index)
    override fun remove(element: Int): Boolean = items.remove(element)
    override fun indexOf(element: Int): Int = items.indexOf(element)
}

class ReadOnlyStrings(private val items: List<String>) : List<String> {
    override val size: Int get() = items.size
    override fun contains(element: String): Boolean = element in items
    override fun containsAll(elements: Collection<String>): Boolean = items.containsAll(elements)
    override fun get(index: Int): String = items[index]
    override fun indexOf(element: String): Int = items.indexOf(element)
    override fun isEmpty(): Boolean = items.isEmpty()
    override fun iterator(): Iterator<String> = items.iterator()
    override fun lastIndexOf(element: String): Int = items.lastIndexOf(element)
    override fun listIterator(): ListIterator<String> = items.listIterator()
    override fun listIterator(index: Int): ListIterator<String> = items.listIterator(index)
    override fun subList(fromIndex: Int, toIndex: Int): List<String> = items.subList(fromIndex, toIndex)
}

abstract class PartialStrings : Collection<String>

open class MoreStrings : AbstractList<String>() {
    override val size: Int get() = 0
    override fun get(index: Int): String = ""
}

class EvenMoreStrings : MoreStrings() {
    override fun contains(element: String): Boolean = false
}

class KeyTable<K, V>(private val map: MutableMap<K, V>) : MutableMap<K, V> by map {
    override fun get(key: K): V? = map[key]
    override fun remove(key: K): V? = map.remove(key)
    override fun getOrDefault(key: K, defaultValue: V): V = map[key] ?: defaultValue
    override fun containsKey(key: K): Boolean = key in map
}

class StringTable : AbstractMutableMap<String, Int>() {
    override val entries: MutableSet<MutableMap.MutableEntry<String, Int>> get() = HashMap<String, Int>().entries
    override fun put(key: String, value: Int): Int? = null
    override fun get(key: String): Int? = 1
    override fun containsValue(value: Int): Boolean = false
}

class Chars(private val s: String) : CharSequence {
    override val length: Int get() = s.length
    override fun get(index: Int): Char = s[index]
    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = s.subSequence(startIndex, endIndex)
}

@JvmInline
value class Wrapped(val items: MutableList<Int>) : MutableCollection<Int> {
    override val size: Int get() = items.size
    override fun contains(element: Int): Boolean = element in items
    override fun containsAll(elements: Collection<Int>): Boolean = items.containsAll(elements)
    override fun isEmpty(): Boolean = items.isEmpty()
    override fun add(element: Int): Boolean = items.add(element)
    override fun addAll(elements: Collection<Int>): Boolean = items.addAll(elements)
    override fun clear() = items.clear()
    override fun iterator(): MutableIterator<Int> = items.iterator()
    override fun remove(element: Int): Boolean = items.remove(element)
    override fun removeAll(elements: Collection<Int>): Boolean = items.removeAll(elements)
    override fun retainAll(elements: Collection<Int>): Boolean = items.retainAll(elements)
}

interface Visitor<R, D> {
    fun visit(data: D): R
    fun visitAll(data: List<D>): List<R> = data.map(::visit)
}

abstract class UnitVisitor<D> : Visitor<Unit, D> {
    abstract override fun visit(data: D)
}

class StringVisitor : UnitVisitor<String>() {
    override fun visit(data: String) {}
    override fun visitAll(data: List<String>): List<Unit> = emptyList()
}

interface Named {
    val name: String
}

open class JvmFieldBase {
    @JvmField
    val name: String = "n"
}

fun anonymousBridges(): Comparator<String> {
    val first = object : Comparator<String> {
        override fun compare(a: String, b: String): Int = a.compareTo(b)
    }
    val second = object : Source<Comparator<String>> {
        override fun next(): Comparator<String> = first
        override fun accept(value: Comparator<String>, other: Comparator<String>): Boolean = value === other
        override val current: Comparator<String> get() = first
        override var slot: Comparator<String> = first
    }
    return second.next()
}

// Overrides a function of the file that is lowered later.
class LaterSourceUser : LaterSource<String>() {
    override fun next(): String = "u"
    override fun remove(element: String): Boolean = false
}
