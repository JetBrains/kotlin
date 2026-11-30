// A member of an external class is external without the modifier, which cannot be written on it.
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

// A member of another class has to declare the modifier itself.
class Regular {
    external fun function()

    fun nonExternalFunction() {}

    class Nested {
        external fun nestedFunction()
    }
}
