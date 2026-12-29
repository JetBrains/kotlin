// ISSUE: KT-86149

import lombok.experimental.SuperBuilder

@SuperBuilder(toBuilder = true)
class A(val a: Int) {
    class ABuilderImpl
}

@SuperBuilder(toBuilder = true)
class B(val a: Int)

fun box(): String {
    val b = B.builder().a(2).build()
    check(b.a == 2)
    val x = A.builder().a(1).build()
    check(x.a == 1)
    val y = A(1).toBuilder().a(3).build()
    check(y.a == 3)
    return "OK"
}
