interface Interface {
    fun function()

    val property: Int
}

abstract class Base : Interface {
    open fun openFunction() {}
}

open class Open : Base() {
    final override fun function() {}

    final override val property: Int
        get() = 0

    override fun openFunction() {}

    final fun explicitlyFinal() {}
}

abstract class Abstract : Base() {
    final override fun function() {}

    abstract override fun openFunction()
}

sealed class Sealed : Base() {
    final override fun function() {}
}

open class WithConstructorProperty(final override val property: Int) : Base() {
    override fun function() {}
}

open class Outer {
    open inner class Inner : Base() {
        final override fun function() {}

        override val property: Int
            get() = 0
    }
}

// An enum entry can override the members of its enum class, so `final` is not redundant there.
enum class Enum : Interface {
    ENTRY {
        override fun inEntry() {}
    },
    FINAL_IN_ENTRY {
        final override fun inEntry() {}
    };

    final override fun function() {}

    override val property: Int
        get() = 0

    open fun inEntry() {}
}

// `final` is redundant on an override in a class which cannot be inherited from, so it should not be rendered.
class Final : Base() {
    final override fun function() {}

    final override val property: Int
        get() = 0
}

object Object : Base() {
    final override fun function() {}

    override val property: Int
        get() = 0
}

interface Derived : Interface {
    override fun function() {}
}
