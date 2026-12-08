// WITH_STDLIB
// FULL_JDK

interface IBase {
    fun id(): Int
}

interface ISub : IBase

open class CBase(val v: Int) : IBase {
    override fun id(): Int = v
}

class CSub1(v: Int) : CBase(v), ISub
class CSub2(v: Int) : CBase(v), ISub

class Holder {
    var mapField: Map<String, Int> = LinkedHashMap()

    fun writeMap() {
        mapField = LinkedHashMap()
    }
}

fun takeInterface(i: IBase): Int = i.id()
fun takeList(list: List<String>): Int = list.size
fun takeIterable(it: Iterable<String>): Int = it.iterator().hashCode()
fun takeCharSeq(cs: CharSequence): Int = cs.length
fun takeComparableInt(c: Comparable<Int>): Int = c.compareTo(0)
fun takeComparableBool(c: Comparable<Boolean>): Int = c.compareTo(false)

fun directCalls(s: CSub1, list: ArrayList<String>, str: String): Int {
    return takeInterface(s) +
        takeList(list) +
        takeIterable(list) +
        takeCharSeq(str) +
        takeComparableInt(42) +
        takeComparableBool(true)
}

fun arrayListToCollection(): Collection<String> {
    val test: Collection<String> = ArrayList()
    return test
}

fun interfaceReturn(s: CSub1): IBase = s

fun inlineInterfaceReceiver(list: List<String>, str: String): Int {
    var count = 0
    list.forEach { count += it.length }
    if (str.isNotEmpty()) count++
    return count
}

fun interfaceMerges(c: Boolean, s1: CSub1, s2: CSub2): Int {
    val a: IBase = if (c) s1 else s2
    var b: IBase = s1
    if (c) {
        b = s2
    }
    val d: IBase = try {
        s1
    } catch (e: RuntimeException) {
        s2
    }
    return a.id() + b.id() + d.id()
}

// 19 CHECKCAST
// 8 CHECKCAST IBase
// 1 CHECKCAST java/util/List
// 1 CHECKCAST java/util/Collection
// 2 CHECKCAST java/lang/Iterable
// 2 CHECKCAST java/lang/CharSequence
// 2 CHECKCAST java/lang/Comparable
// 2 CHECKCAST java/util/Map
