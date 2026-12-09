// `expect` is only applicable to a top-level declaration: a member of an `expect` class is `expect` without the modifier.
expect class Expect {
    fun function()

    val property: Int

    var mutableProperty: String

    fun String.extensionFunction()

    class Nested {
        fun nestedFunction()

        class DeeplyNested
    }

    inner class Inner

    interface NestedInterface {
        fun interfaceFunction()
    }

    object NestedObject

    enum class NestedEnum {
        ENTRY
    }

    companion object {
        fun companionFunction()

        val companionProperty: Int
    }
}

expect interface ExpectInterface {
    fun function()

    val property: Int
}

expect object ExpectObject {
    fun function()
}

expect enum class ExpectEnum {
    ENTRY;

    fun function()
}

expect annotation class ExpectAnnotation(val value: Int)

expect class ExpectWithConstructorProperty(val x: Int, y: String)

expect fun topLevelFunction()

expect val topLevelProperty: Int

expect fun String.topLevelExtensionFunction()

// `actual` has to be written on every member.
actual class Actual {
    actual fun function() {}

    actual val property: Int = 0

    actual class Nested {
        actual fun nestedFunction() {}
    }

    actual companion object {
        actual fun companionFunction() {}
    }
}
