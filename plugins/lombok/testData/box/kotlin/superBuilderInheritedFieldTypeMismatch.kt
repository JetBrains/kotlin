// ISSUE: KT-86149

import lombok.experimental.SuperBuilder

@SuperBuilder
open class Parent(val a: String)

@SuperBuilder
class Child(a: Int, val b: Int) : Parent(a.toString())

fun box(): String {
    Child.builder().a("1").b(2).build()
    return "OK"
}
