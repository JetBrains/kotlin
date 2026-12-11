// LANGUAGE: +NestedTypeAliases +ImprovedTypeParameterCapturing

package test

import test.C.TA

abstract class A<X> {
    open inner class Inner(val x: X)
}

class C : A<String>() {
    typealias TA = Inner

    inner class Sub : TA("O")

    fun make(): TA = TA("K")
}

fun box(): String {
    val c = C()
    val k: C.TA = c.make()
    val ref = c::TA
    return c.Sub().x + k.x + ref("").x
}
