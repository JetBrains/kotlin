// KIND: STANDALONE
// MODULE: SubscriptOverrides
// FILE: subscript_overrides.kt

// Overriding `get`s reuse the inherited subscript, which dispatches through the overridable `_get`.

open class Base {
    open operator fun get(index: Int): String = "base$index"
}

open class Derived : Base() {
    override operator fun get(index: Int): String = "derived$index"
}

class GrandDerived : Derived() {
    override operator fun get(index: Int): String = "grandDerived$index"

    operator fun set(index: Int, value: String) {}
}

class Overloading : Base() {
    operator fun get(key: String): String = "overloading$key"
}

abstract class AbstractBase {
    abstract operator fun get(index: Int): String
}

class AbstractImpl : AbstractBase() {
    override operator fun get(index: Int): String = "abstractImpl$index"
}

interface Indexed {
    operator fun get(index: Int): String
}

class IndexedImpl : Indexed {
    override operator fun get(index: Int): String = "indexedImpl$index"
}

class IndexedDerived : Base(), Indexed {
    override operator fun get(index: Int): String = "indexedDerived$index"
}

interface DerivedIndexed : Indexed {
    override operator fun get(index: Int): String
}

interface DerivedReadWriteIndexed : Indexed {
    override operator fun get(index: Int): String

    operator fun set(index: Int, value: String)
}

class DerivedIndexedImpl : DerivedIndexed {
    override operator fun get(index: Int): String = "derivedIndexedImpl$index"
}

class DerivedReadWriteIndexedImpl : DerivedReadWriteIndexed {
    var last: String = ""

    override operator fun get(index: Int): String = "derivedReadWriteIndexedImpl$index"

    override operator fun set(index: Int, value: String) {
        last = value
    }
}

interface DefaultIndexed {
    operator fun get(index: Int): String = "defaultIndexed$index"
}

interface DerivedDefaultIndexed : DefaultIndexed {
    override operator fun get(index: Int): String = "derivedDefaultIndexed$index"
}

class DefaultIndexedImpl : DefaultIndexed

class DerivedDefaultIndexedImpl : DerivedDefaultIndexed

fun anonymousIndexed(): Indexed = object : Indexed {
    override operator fun get(index: Int): String = "anonymousIndexed$index"
}

fun anonymousDerivedReadWriteIndexed(): DerivedReadWriteIndexed = object : DerivedReadWriteIndexed {
    private val items = mutableMapOf<Int, String>()

    override operator fun get(index: Int): String = items[index] ?: "anonymousDerivedReadWriteIndexed$index"

    override operator fun set(index: Int, value: String) {
        items[index] = value
    }
}
