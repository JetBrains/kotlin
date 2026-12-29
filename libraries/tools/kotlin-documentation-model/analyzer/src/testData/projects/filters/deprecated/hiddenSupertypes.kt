// MODULE: main
// FILE: test/Child.kt
package test

@Deprecated("hidden", level = DeprecationLevel.HIDDEN)
open class HiddenBase {
    open fun baseFun() {}

    fun inheritedFromHidden() {}
}

@Deprecated("hidden", level = DeprecationLevel.HIDDEN)
interface HiddenInterface {
    fun interfaceFun()
}

@Deprecated("error", level = DeprecationLevel.ERROR)
interface ErrorInterface {
    fun errorInterfaceFun()
}

interface VisibleInterface {
    fun visibleInterfaceFun()
}

class Child : HiddenBase(), HiddenInterface, ErrorInterface, VisibleInterface {
    override fun baseFun() {}

    override fun interfaceFun() {}

    override fun errorInterfaceFun() {}

    override fun visibleInterfaceFun() {}
}
