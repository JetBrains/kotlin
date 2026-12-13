fun takeB(b: Boolean) = Unit

fun test() {
    var a: Any?
    a = 42
    // The compiler analyzes a lambda on the left side of `==` before the right side
    takeB({ a = null } == (<expr>a</expr> + 1) as Any)
}
