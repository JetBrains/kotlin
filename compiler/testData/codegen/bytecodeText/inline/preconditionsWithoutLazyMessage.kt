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

// 0 INVOKEVIRTUAL java/lang/Object\.toString
// 0 ASTORE
