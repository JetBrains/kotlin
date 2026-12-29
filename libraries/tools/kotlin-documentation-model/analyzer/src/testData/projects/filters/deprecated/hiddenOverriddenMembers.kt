// MODULE: main
// FILE: test/Child.kt
package test

open class Base {
    @Deprecated("hidden", level = DeprecationLevel.HIDDEN)
    open fun hiddenFun() {}

    @Deprecated("hidden", level = DeprecationLevel.HIDDEN)
    open val hiddenProperty: Int = 1

    @Deprecated("hidden", level = DeprecationLevel.HIDDEN)
    fun hiddenInherited() {}

    @Deprecated("error", level = DeprecationLevel.ERROR)
    open fun errorFun() {}

    open fun visibleFun() {}
}

class Child : Base() {
    override fun hiddenFun() {}

    override val hiddenProperty: Int = 2

    override fun errorFun() {}

    override fun visibleFun() {}
}
