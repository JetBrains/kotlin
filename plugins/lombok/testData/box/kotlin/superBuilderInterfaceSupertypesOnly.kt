// ISSUE: KT-86149

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

interface Named {
    val name: String
}

// The entity's supertypes are interfaces only, so FIR doesn't list `Any` among them explicitly.
@SuperBuilder
class Person(override val name: String, val age: Int) : Named

@SuperBuilder
open class Base(override val name: String) : Named, Comparable<Base> {
    override fun compareTo(other: Base): Int = name.compareTo(other.name)
}

@SuperBuilder
class Derived(name: String, val extra: Int) : Base(name)

fun box(): String {
    val person = Person.builder().name("Ann").age(30).build()
    assertEquals("Ann", person.name)
    assertEquals(30, person.age)

    val base = Base.builder().name("b").build()
    assertEquals("b", base.name)

    val derived = Derived.builder().name("d").extra(1).build()
    assertEquals("d", derived.name)
    assertEquals(1, derived.extra)
    assertEquals(true, base < derived)

    return "OK"
}
