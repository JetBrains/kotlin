interface Plain

sealed interface Sealed {
    fun abstractMember()

    fun openMember() {}

    class NestedClass : Sealed {
        override fun abstractMember() {}
    }

    interface NestedPlain : Sealed

    sealed interface NestedSealed : Sealed
}

private sealed interface PrivateSealed

sealed interface GenericSealed<out T> : Sealed

// `abstract` is implicit for an interface, so it should not be rendered.
abstract interface ExplicitlyAbstract

fun interface Functional {
    fun run()
}

sealed class SealedClass : Sealed

abstract class AbstractClass : Sealed

annotation class Annotation

enum class Enum : Sealed {
    ENTRY;

    override fun abstractMember() {}
}

object Object : Sealed {
    override fun abstractMember() {}
}
