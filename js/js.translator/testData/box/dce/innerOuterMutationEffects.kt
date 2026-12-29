// ONLY_IR_DCE
// ENABLE_UNUSED_PROPERTY_DCE

class Outer {
    var n = 0

    inner class Inner {
        init {
            this@Outer.n = 7
        }
    }

    fun spawn(): Any = Inner()
}

fun makeInner(outer: Outer): Any = outer.spawn()

class Holder(outer: Outer) {
    val unused = makeInner(outer)
}

fun box(): String {
    val outer = Outer()
    Holder(outer)
    if (outer.n != 7) return "Inner constructor outer mutation: ${outer.n}"
    return "OK"
}
