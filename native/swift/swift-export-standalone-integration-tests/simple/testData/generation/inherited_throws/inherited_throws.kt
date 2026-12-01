// KIND: STANDALONE
// MODULE: main
// FILE: main.kt

// KT-92014: an override that omits `@Throws` inherits it from the overridden member.

open class Base {
    @Throws(Throwable::class)
    open fun foo(): String = "foo"
}

open class KotlinSubclass : Base() {
    override fun foo(): String = "inherited"
}

class FinalKotlinSubclass : Base() {
    override fun foo(): String = "inherited"
}

class GrandSubclass : KotlinSubclass() {
    override fun foo(): String = "grand"
}

interface ThrowingInterface {
    @Throws(Throwable::class)
    fun bar(): String
}

class InterfaceImpl : ThrowingInterface {
    override fun bar(): String = "impl"
}
