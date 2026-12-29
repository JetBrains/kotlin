// ISSUE: KT-86149

import lombok.experimental.SuperBuilder

@SuperBuilder
open class Parent<T>(val a: List<T> = emptyList())

@SuperBuilder
class Child(a: List<Int>) : Parent<Int>(a)

fun box(): String {
    Child.builder().build()
    return "OK"
}
