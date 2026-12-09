// KIND: STANDALONE
// MODULE: Main
// FILE: exceptions.kt

// FIXME: error: this annotation is not applicable to target 'getter'. Applicable targets: function, constructor
//val variableWithThrowingGetter: String
//    @Throws(Exception::class)
//    get() { error("variableWithThrowingGetter") }

@Throws(Exception::class)
fun throwingFunctionThatThrows(value: String): Any {
    error("fatal – $value")
}

// KT-92014: an override that omits `@Throws` inherits it from the overridden member and must be exported as throwing.

class InheritedThrowsException(message: String) : RuntimeException(message)

open class ThrowsBase {
    @Throws(Throwable::class)
    open fun foo(fail: Boolean): String = if (fail) throw InheritedThrowsException("base") else "base"
}

open class OpenThrowsSubclass : ThrowsBase() {
    override fun foo(fail: Boolean): String = if (fail) throw InheritedThrowsException("open") else "open"
}

class FinalThrowsSubclass : ThrowsBase() {
    override fun foo(fail: Boolean): String = if (fail) throw InheritedThrowsException("final") else "final"
}

// Inherits `@Throws` through an intermediate override that omits it as well.
class GrandThrowsSubclass : OpenThrowsSubclass() {
    override fun foo(fail: Boolean): String = if (fail) super.foo(fail) else "grand"
}

interface ThrowsInterface {
    @Throws(Throwable::class)
    fun bar(fail: Boolean): String
}

class ThrowsInterfaceImpl : ThrowsInterface {
    override fun bar(fail: Boolean): String = if (fail) throw InheritedThrowsException("impl") else "impl"
}

class NonConstructible {
    @Throws(Exception::class)
    constructor(value: String) {
        error("fatal – $value")
    }
}

class SampleException(message: String) : Exception(message)

@Throws(SampleException::class)
fun throwingNothingCustom(value: String): Nothing = throw SampleException("custom – $value")

@Throws(IllegalStateException::class)
fun throwingNothingStdlib(value: String): Nothing = throw IllegalStateException("stdlib – $value")
