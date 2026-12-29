// ISSUE: KT-86149

// MODULE: lib
// FILE: Parent.kt
package lib

import lombok.experimental.SuperBuilder

@SuperBuilder
open class Parent(val a: String)

// MODULE: main(lib)
// FILE: test.kt
import lombok.experimental.SuperBuilder
import lib.Parent

@SuperBuilder(toBuilder = true)
class Child(a: String) : Parent(a)

fun box(): String {
    Child.builder()
    return "OK"
}
