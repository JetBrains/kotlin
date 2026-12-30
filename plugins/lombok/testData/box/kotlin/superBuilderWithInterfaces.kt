// ISSUE: KT-86149

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

interface Named {
    val name: String
    fun greet(): String = "Hello, $name"
}

interface Aged {
    val age: Int
}

// The root of the builder hierarchy may extend a class which has no builder, as long as it has a constructor
// the root's primary constructor can delegate to.
abstract class Base {
    open val kind: String get() = "base"
}

@SuperBuilder
open class Person(override val name: String) : Base(), Named

@SuperBuilder
class Adult(name: String, override val age: Int) : Person(name), Aged {
    override val <!BUILDER_PROPERTY_NOT_INCLUDED!>kind<!>: String get() = "adult"
}

fun box(): String {
    val adult = Adult.builder().name("Ann").age(30).build()
    assertEquals("Ann", adult.name)
    assertEquals(30, adult.age)
    assertEquals("Hello, Ann", adult.greet())
    assertEquals("adult", adult.kind)

    val named: Named = Person.builder().name("Bob").build()
    assertEquals("Hello, Bob", named.greet())
    assertEquals("base", (named as Base).kind)

    return "OK"
}
