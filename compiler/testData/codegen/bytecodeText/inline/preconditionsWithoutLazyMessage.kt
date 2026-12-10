// WITH_STDLIB

fun testRequire(cond: Boolean) {
    require(cond)
}

fun testRequireNotNull(x: String?): String {
    return requireNotNull(x)
}

fun testCheck(cond: Boolean) {
    check(cond)
}

fun testCheckNotNull(x: String?): String {
    return checkNotNull(x)
}

// 3 INVOKEVIRTUAL java/lang/Object\.toString
// 3 ASTORE
