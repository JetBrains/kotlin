// TARGET_PLATFORM: JS

external class External(val constructorProperty: Int) {
    fun function()

    val property: Int

    var mutableProperty: String

    class Nested {
        fun nestedFunction()

        class DeeplyNested
    }

    interface NestedInterface {
        fun interfaceFunction()
    }

    object NestedObject

    companion object {
        fun companionFunction()

        val companionProperty: Int
    }
}

external interface ExternalInterface {
    fun function()

    val property: Int
}

external object ExternalObject {
    fun function()
}

external enum class ExternalEnum {
    ENTRY;

    fun function()
}

external fun topLevelFunction()

external val topLevelProperty: Int
