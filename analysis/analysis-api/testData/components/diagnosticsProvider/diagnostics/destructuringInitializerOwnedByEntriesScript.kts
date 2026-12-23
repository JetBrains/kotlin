class A {
    operator fun component1(): String = ""
}

val (a1, a2) = A()
val (b1: Int) = A()
