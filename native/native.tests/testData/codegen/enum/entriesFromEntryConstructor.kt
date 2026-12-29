enum class E {
    A, B {
        val size = entries.size
        override fun foo() = "$size ${values().size}"
    }, C;

    open fun foo() = name
}

fun box(): String {
    val result = E.B.foo()
    return if (result == "3 3") "OK" else "FAIL: $result"
}
