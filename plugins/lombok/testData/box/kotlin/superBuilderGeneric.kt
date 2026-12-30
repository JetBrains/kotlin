// ISSUE: KT-86149
// WITH_STDLIB
// FIR_DUMP

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

@SuperBuilder
open class Box<BT>(val value: BT)

// The type parameter is passed on.
@SuperBuilder
open class NamedBox<NT>(value: NT, val name: String) : Box<NT>(value)

// The type argument is fixed.
@SuperBuilder
class IntBox(value: Int, val doubled: Int) : Box<Int>(value)

// A child adds a type parameter of its own.
@SuperBuilder
class PairBox<T, U>(value: T, name: String, val second: U) : NamedBox<T>(value, name)

// Bounded type parameters.
@SuperBuilder
open class NumberHolder<N : Number>(val number: N)

@SuperBuilder
class ComparableNumberHolder<N>(number: N, val limit: N) : NumberHolder<N>(number)
        where N : Number, N : Comparable<N>

fun box(): String {
    val box: Box<String> = Box.builder<String>().value("v").build()
    assertEquals("v", box.value)

    val named: NamedBox<Int> = NamedBox.builder<Int>().value(1).name("one").build()
    assertEquals(1, named.value)
    assertEquals("one", named.name)

    val intBox: IntBox = IntBox.builder().value(2).doubled(4).build()
    assertEquals(2, intBox.value)
    assertEquals(4, intBox.doubled)

    val pair = PairBox.builder<String, Long>().value("a").name("n").second(3L).build()
    assertEquals("a", pair.value)
    assertEquals("n", pair.name)
    assertEquals(3L, pair.second)

    val holder = ComparableNumberHolder.builder<Int>().number(5).limit(10).build()
    assertEquals(5, holder.number)
    assertEquals(10, holder.limit)
    assertEquals(true, holder.number < holder.limit)

    val inferred: NumberHolder<Double> = NumberHolder.builder<Double>().number(1.5).build()
    assertEquals(1.5, inferred.number)

    return "OK"
}
