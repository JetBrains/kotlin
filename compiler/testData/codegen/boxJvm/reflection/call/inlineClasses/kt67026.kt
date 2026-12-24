// TARGET_BACKEND: JVM
// WITH_REFLECT
// IGNORE_BACKEND: JVM
// NPE in Z.toString: reflection boxes a null result of type Z? into Z(null)

import kotlin.reflect.full.memberProperties
import kotlin.test.assertEquals

@JvmInline
value class Z(val value: String) {
    override fun toString(): String = value.toString()
}

@JvmInline
value class N(val value: String?)

data class D(val z: Z?)

class C {
    var member: Z? = null
    fun function(z: Z? = null): Z? = z
    val nullableUnderlying: N = N(null)
}

var topLevel: Z? = null

val String.ext: Z?
    get() = null

fun box(): String {
    val p = D::class.memberProperties.single()
    assertEquals(null, p.get(D(null)))
    assertEquals("null", p.get(D(null)).toString())

    val c = C()
    assertEquals(null, C::member.call(c))
    assertEquals(null, C::member.getter.call(c))
    assertEquals(null, C::member.callBy(mapOf(C::member.parameters.single() to c)))
    assertEquals(null, c::member.call())
    assertEquals(null, c::member.getter.call())

    assertEquals(null, ::topLevel.call())
    assertEquals(null, ::topLevel.getter.call())
    assertEquals(null, ::topLevel.callBy(emptyMap()))

    assertEquals(null, String::ext.call(""))
    assertEquals(null, String::ext.getter.call(""))
    assertEquals(null, ""::ext.call())

    assertEquals(null, C::function.call(c, null))
    assertEquals(null, C::function.callBy(mapOf(C::function.parameters.first() to c)))
    assertEquals(null, c::function.call(null))
    assertEquals(Z("a"), c::function.call(Z("a")))

    assertEquals(N(null), C::nullableUnderlying.call(c))
    assertEquals(N(null), C::nullableUnderlying.getter.call(c))

    return "OK"
}
