// TARGET_BACKEND: JVM
// WITH_REFLECT
// ISSUE: KT-92144
package test

import kotlin.enums.enumEntries
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.reflect.*

enum class E { A, B, C }

private fun check(p: KProperty0<*>) {
    val name = "entries"
    assertEquals(name, p.name)
    assertEquals(emptyList(), p.parameters)
    assertEquals(emptyList(), p.typeParameters)
    assertEquals("kotlin.enums.EnumEntries<test.E>", p.returnType.toString())
    assertEquals(KVisibility.PUBLIC, p.visibility)

    assertTrue(p.isFinal)
    assertFalse(p.isOpen)
    assertFalse(p.isAbstract)
    assertFalse(p.isSuspend)
    assertFalse(p.isLateinit)
    assertFalse(p.isConst)

    val getter = p.getter
    assertEquals("<get-$name>", getter.name)
    assertEquals(emptyList(), getter.parameters)
    assertEquals(emptyList(), getter.typeParameters)
    assertEquals("kotlin.enums.EnumEntries<test.E>", getter.returnType.toString())
    assertEquals(KVisibility.PUBLIC, getter.visibility)

    assertTrue(getter.isFinal)
    assertFalse(getter.isOpen)
    assertFalse(getter.isAbstract)
    assertFalse(getter.isSuspend)
    assertFalse(getter.isInline)
    assertFalse(getter.isExternal)
    assertFalse(getter.isOperator)
    assertFalse(getter.isInfix)

    assertEquals(p, getter.property)
    assertEquals("getter of $p", getter.toString())

    if (Class.forName("kotlin.reflect.jvm.internal.SystemPropertiesKt").getMethod("getUseK1Implementation").invoke(null) != true) {
        val result = enumEntries<E>()
        assertEquals(result, p.get())
        assertEquals(result, p.invoke())
        assertEquals(result, p.call())
        assertEquals(result, p.callBy(emptyMap()))
        assertEquals(result, getter())
        assertEquals(result, getter.call())
        assertEquals(result, getter.callBy(emptyMap()))
    }

    assertFalse(p is KMutableProperty0<*>)
}

fun box(): String {
    val entries1 = E::entries
    check(entries1)
    val entries2 = E::class.members.single { it.name == "entries" } as KProperty0<*>
    check(entries2)
    assertEquals(entries1, entries2)
    assertEquals(entries2, entries1)
    assertEquals(entries1.hashCode(), entries2.hashCode())
    assertEquals("val entries: kotlin.enums.EnumEntries<test.E>", entries1.toString())
    assertEquals("val entries: kotlin.enums.EnumEntries<test.E>", entries2.toString())

    return "OK"
}
