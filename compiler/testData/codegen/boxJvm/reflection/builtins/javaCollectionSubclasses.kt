// TARGET_BACKEND: JVM
// WITH_REFLECT
// FULL_JDK
// FILE: test/JavaList.java
package test;

import java.util.*;

public class JavaList extends ArrayList<String> {
    @Override
    public boolean contains(Object o) {
        return "contains".equals(o);
    }

    @Override
    public int indexOf(Object o) {
        return 42;
    }

    @Override
    public boolean remove(Object o) {
        return "remove".equals(o);
    }

    @Override
    public String remove(int index) {
        return "removeAt" + index;
    }

    @Override
    public boolean containsAll(Collection<?> c) {
        return c.contains("containsAll");
    }

    @Override
    public int size() {
        return 3;
    }
}

// FILE: test/JavaGenericList.java
package test;

import java.util.*;

public class JavaGenericList<T> extends ArrayList<T> {
    @Override
    public boolean contains(Object o) {
        return true;
    }

    @Override
    public boolean removeAll(Collection<?> c) {
        return true;
    }
}

// FILE: test/JavaMap.java
package test;

import java.util.*;

public class JavaMap extends HashMap<String, Integer> {
    @Override
    public Integer get(Object key) {
        return 42;
    }

    @Override
    public boolean containsKey(Object key) {
        return "containsKey".equals(key);
    }

    @Override
    public boolean containsValue(Object value) {
        return Integer.valueOf(1).equals(value);
    }

    @Override
    public Integer remove(Object key) {
        return 239;
    }

    @Override
    public Set<String> keySet() {
        return Collections.singleton("keys");
    }
}

// FILE: box.kt
package test

import kotlin.reflect.KCallable
import kotlin.reflect.KClass
import kotlin.reflect.full.declaredMembers
import kotlin.test.assertEquals

class KotlinSubclassOfJavaList : JavaList()

class KotlinSubclassOfJavaMap : JavaMap() {
    override fun containsKey(key: String): Boolean = key == "Kotlin"
}

private fun KClass<*>.member(name: String, parameterCount: Int = 1): KCallable<*> =
    members.single { it.name == name && it.parameters.size == parameterCount }

private fun check(expected: String, klass: KClass<*>, name: String, parameterCount: Int = 1) {
    assertEquals(expected, klass.member(name, parameterCount).toString())
}

fun box(): String {
    for (klass in listOf(JavaList::class, KotlinSubclassOfJavaList::class)) {
        val name = klass.qualifiedName
        check("fun $name.contains(kotlin.String!): kotlin.Boolean", klass, "contains", 2)
        check("fun $name.indexOf(kotlin.String!): kotlin.Int", klass, "indexOf", 2)
        check("fun $name.containsAll(kotlin.collections.Collection<kotlin.String!>): kotlin.Boolean", klass, "containsAll", 2)
        check("fun $name.remove(kotlin.String!): kotlin.Boolean", klass, "remove", 2)
        check("fun $name.removeAt(kotlin.Int): kotlin.String!", klass, "removeAt", 2)
        check("val $name.size: kotlin.Int", klass, "size")
        check("fun $name.lastIndexOf(kotlin.String!): kotlin.Int", klass, "lastIndexOf", 2)

        val list = if (klass == JavaList::class) JavaList() else KotlinSubclassOfJavaList()
        assertEquals(true, klass.member("contains", 2).call(list, "contains"))
        assertEquals(false, klass.member("contains", 2).call(list, "remove"))
        assertEquals(42, klass.member("indexOf", 2).call(list, ""))
        assertEquals(true, klass.member("containsAll", 2).call(list, listOf("containsAll")))
        assertEquals(true, klass.member("remove", 2).call(list, "remove"))
        assertEquals("removeAt1", klass.member("removeAt", 2).call(list, 1))
        assertEquals(3, klass.member("size").call(list))
        assertEquals(-1, klass.member("lastIndexOf", 2).call(list, ""))
    }

    assertEquals(
        listOf(
            "fun test.JavaList.contains(kotlin.String!): kotlin.Boolean",
            "fun test.JavaList.containsAll(kotlin.collections.Collection<kotlin.String!>): kotlin.Boolean",
            "fun test.JavaList.indexOf(kotlin.String!): kotlin.Int",
            "fun test.JavaList.remove(kotlin.String!): kotlin.Boolean",
            "fun test.JavaList.removeAt(kotlin.Int): kotlin.String!",
            "val test.JavaList.size: kotlin.Int",
        ),
        JavaList::class.declaredMembers.map { it.toString() }.sorted(),
    )
    assertEquals(emptyList(), KotlinSubclassOfJavaList::class.declaredMembers)

    val javaList = JavaList()
    assertEquals("fun test.JavaList.contains(kotlin.String!): kotlin.Boolean", JavaList::contains.toString())
    assertEquals(true, JavaList::contains.call(javaList, "contains"))
    assertEquals("fun test.JavaList.removeAt(kotlin.Int): kotlin.String!", JavaList::removeAt.toString())
    assertEquals("removeAt2", JavaList::removeAt.call(javaList, 2))
    assertEquals(JavaList::class.member("contains", 2), JavaList::contains)
    assertEquals(JavaList::class.member("removeAt", 2), JavaList::removeAt)

    check("fun test.JavaGenericList<T>.contains(T!): kotlin.Boolean", JavaGenericList::class, "contains", 2)
    check("fun test.JavaGenericList<T>.removeAll(kotlin.collections.Collection<T!>): kotlin.Boolean", JavaGenericList::class, "removeAll", 2)
    check("fun test.JavaGenericList<T>.indexOf(T!): kotlin.Int", JavaGenericList::class, "indexOf", 2)
    assertEquals(true, JavaGenericList::class.member("contains", 2).call(JavaGenericList<String>(), 42))

    check("fun test.JavaMap.get(kotlin.String!): kotlin.Int?", JavaMap::class, "get", 2)
    check("fun test.JavaMap.containsKey(kotlin.String!): kotlin.Boolean", JavaMap::class, "containsKey", 2)
    check("fun test.JavaMap.containsValue(kotlin.Int!): kotlin.Boolean", JavaMap::class, "containsValue", 2)
    check("fun test.JavaMap.remove(kotlin.String!): kotlin.Int?", JavaMap::class, "remove", 2)
    check("fun test.JavaMap.remove(kotlin.String!, kotlin.Int!): kotlin.Boolean", JavaMap::class, "remove", 3)
    check("val test.JavaMap.keys: kotlin.collections.MutableSet<kotlin.String!>", JavaMap::class, "keys")
    assertEquals(emptyList(), JavaMap::class.members.filter { it.name == "keySet" })
    val map = JavaMap()
    assertEquals(42, JavaMap::class.member("get", 2).call(map, ""))
    assertEquals(true, JavaMap::class.member("containsKey", 2).call(map, "containsKey"))
    assertEquals(true, JavaMap::class.member("containsValue", 2).call(map, 1))
    assertEquals(239, JavaMap::class.member("remove", 2).call(map, ""))
    assertEquals(setOf("keys"), JavaMap::class.member("keys").call(map))
    assertEquals("fun test.JavaMap.get(kotlin.String!): kotlin.Int?", JavaMap::get.toString())
    assertEquals(42, JavaMap::get.call(map, ""))

    check("fun test.KotlinSubclassOfJavaMap.containsKey(kotlin.String): kotlin.Boolean", KotlinSubclassOfJavaMap::class, "containsKey", 2)
    check("fun test.KotlinSubclassOfJavaMap.containsValue(kotlin.Int!): kotlin.Boolean", KotlinSubclassOfJavaMap::class, "containsValue", 2)
    val kotlinMap = KotlinSubclassOfJavaMap()
    assertEquals(true, KotlinSubclassOfJavaMap::containsKey.call(kotlinMap, "Kotlin"))
    assertEquals(42, KotlinSubclassOfJavaMap::class.member("get", 2).call(kotlinMap, ""))

    return "OK"
}
