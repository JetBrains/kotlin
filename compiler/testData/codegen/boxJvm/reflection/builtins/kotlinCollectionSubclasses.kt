// TARGET_BACKEND: JVM
// WITH_REFLECT
package test

import kotlin.reflect.KCallable
import kotlin.reflect.KClass
import kotlin.test.assertEquals

class I : Iterable<String> {
    override fun iterator(): Iterator<String> = listOf("OK").iterator()
}

class L : List<String> by listOf("OK")

class ML : MutableList<String> by mutableListOf("OK")

class S : Set<String> by setOf("OK")

class M : Map<String, String> by mapOf("answer" to "OK")

class MM : MutableMap<String, String> by mutableMapOf("answer" to "OK")

private fun KClass<*>.member(name: String, parameterCount: Int = 1): KCallable<*> =
    members.single { it.name == name && it.parameters.size == parameterCount }

private fun check(expected: String, klass: KClass<*>, name: String, parameterCount: Int = 1) {
    assertEquals(expected, klass.member(name, parameterCount).toString())
}

fun box(): String {
    check("val kotlin.collections.List<E>.size: kotlin.Int", List::class, "size")
    check("fun kotlin.collections.List<E>.contains(E): kotlin.Boolean", List::class, "contains", 2)
    check("fun kotlin.collections.List<E>.spliterator(): java.util.Spliterator<E!>", List::class, "spliterator")
    assertEquals(emptyList(), List::class.members.filter { it.name == "add" })
    assertEquals(emptyList(), List::class.members.filter { it.name == "removeAt" })
    assertEquals(emptyList(), List::class.members.filter { it.name == "removeIf" })
    check("val kotlin.collections.Map<K, V>.keys: kotlin.collections.Set<K>", Map::class, "keys")
    assertEquals(emptyList(), Map::class.members.filter { it.name == "keySet" })
    assertEquals(emptyList(), Map::class.members.filter { it.name == "put" })

    check("fun test.I.iterator(): kotlin.collections.Iterator<kotlin.String>", I::class, "iterator")
    check("fun test.I.spliterator(): java.util.Spliterator<kotlin.String>", I::class, "spliterator")
    assertEquals("OK", I::iterator.call(I()).next())

    check("val test.L.size: kotlin.Int", L::class, "size")
    check("fun test.L.get(kotlin.Int): kotlin.String", L::class, "get", 2)
    check("fun test.L.contains(kotlin.String): kotlin.Boolean", L::class, "contains", 2)
    check("fun test.L.spliterator(): java.util.Spliterator<kotlin.String!>", L::class, "spliterator")
    assertEquals(emptyList(), L::class.members.filter { it.name == "add" })
    assertEquals(emptyList(), L::class.members.filter { it.name == "removeAt" })
    assertEquals(emptyList(), L::class.members.filter { it.name == "removeIf" })
    val list = L()
    assertEquals(1, L::size.get(list))
    assertEquals("OK", L::get.call(list, 0))
    assertEquals(true, L::class.member("contains", 2).call(list, "OK"))

    check("val test.ML.size: kotlin.Int", ML::class, "size")
    check("fun test.ML.contains(kotlin.String): kotlin.Boolean", ML::class, "contains", 2)
    check("fun test.ML.removeAt(kotlin.Int): kotlin.String", ML::class, "removeAt", 2)
    check("fun test.ML.remove(kotlin.String): kotlin.Boolean", ML::class, "remove", 2)
    check("fun test.ML.removeIf(java.util.function.Predicate<in kotlin.String>): kotlin.Boolean", ML::class, "removeIf", 2)
    check("fun test.ML.replaceAll(java.util.function.UnaryOperator<kotlin.String>): kotlin.Unit", ML::class, "replaceAll", 2)
    check("fun test.ML.spliterator(): java.util.Spliterator<kotlin.String!>", ML::class, "spliterator")
    val mutableList = ML()
    assertEquals(1, ML::size.get(mutableList))
    assertEquals(true, ML::class.member("add", 2).call(mutableList, "A"))
    assertEquals("OK", ML::removeAt.call(mutableList, 0))
    assertEquals(true, ML::class.member("remove", 2).call(mutableList, "A"))
    assertEquals(0, mutableList.size)

    check("val test.S.size: kotlin.Int", S::class, "size")
    check("fun test.S.contains(kotlin.String): kotlin.Boolean", S::class, "contains", 2)
    assertEquals(emptyList(), S::class.members.filter { it.name == "add" })
    assertEquals(true, S::contains.call(S(), "OK"))

    check("val test.M.size: kotlin.Int", M::class, "size")
    check("val test.M.keys: kotlin.collections.Set<kotlin.String>", M::class, "keys")
    check("val test.M.entries: kotlin.collections.Set<kotlin.collections.Map.Entry<kotlin.String, kotlin.String>>", M::class, "entries")
    check("fun test.M.get(kotlin.String): kotlin.String?", M::class, "get", 2)
    check("fun test.M.containsKey(kotlin.String): kotlin.Boolean", M::class, "containsKey", 2)
    assertEquals(emptyList(), M::class.members.filter { it.name == "keySet" })
    assertEquals(emptyList(), M::class.members.filter { it.name == "entrySet" })
    assertEquals(emptyList(), M::class.members.filter { it.name == "put" })
    val map = M()
    assertEquals(1, M::size.get(map))
    assertEquals(setOf("answer"), M::keys.get(map))
    assertEquals("OK", M::get.call(map, "answer"))

    check("val test.MM.keys: kotlin.collections.MutableSet<kotlin.String>", MM::class, "keys")
    check("val test.MM.entries: kotlin.collections.MutableSet<kotlin.collections.MutableMap.MutableEntry<kotlin.String, kotlin.String>>", MM::class, "entries")
    check("fun test.MM.put(kotlin.String, kotlin.String): kotlin.String?", MM::class, "put", 3)
    check("fun test.MM.remove(kotlin.String): kotlin.String?", MM::class, "remove", 2)
    assertEquals(emptyList(), MM::class.members.filter { it.name == "keySet" })
    val mutableMap = MM()
    assertEquals(null, MM::put.call(mutableMap, "key", "value"))
    assertEquals("value", MM::get.call(mutableMap, "key"))
    assertEquals("OK", MM::class.member("remove", 2).call(mutableMap, "answer"))
    assertEquals(1, MM::size.get(mutableMap))

    return "OK"
}
