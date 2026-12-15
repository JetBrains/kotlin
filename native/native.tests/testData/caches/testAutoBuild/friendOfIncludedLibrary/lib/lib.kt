open class Base {
    internal open fun foo() = 1
    internal val bar get() = 2
    fun callFoo() = foo()
}

internal fun internalTopLevel() = 3
