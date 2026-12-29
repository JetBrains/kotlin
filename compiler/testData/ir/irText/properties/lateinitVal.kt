// LANGUAGE: +LateinitVals

annotation class OnSetter

annotation class OnParameter

open class Base {
    open lateinit val value: String

    lateinit val restricted: String
        private set

    @set:OnSetter
    @setparam:OnParameter
    lateinit val annotated: String

    fun assign() {
        value = "assigned"
        restricted = "assigned"
    }
}

class Inherits : Base()

class Overrides : Base() {
    override var value: String = "var"
}

lateinit val topLevel: Int?

fun assignThroughBase(base: Base) {
    base.value = "through base"
    topLevel = null
}
