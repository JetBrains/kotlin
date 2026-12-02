// KIND: STANDALONE
// MODULE: main
// FILE: main.kt

// KT-92017: Swift only allows effectful accessors on read-only subscripts, and setters can never throw.

class ThrowingGetter {
    @Throws(Throwable::class)
    operator fun get(index: Int): String = "item$index"
}

class ThrowingGetterWithSetter {
    @Throws(Throwable::class)
    operator fun get(index: Int): String = "item$index"

    operator fun set(index: Int, value: String) {}
}

class ThrowingSetter {
    operator fun get(index: Int): String = "item$index"

    @Throws(Throwable::class)
    operator fun set(index: Int, value: String) {}
}

class ThrowingArithmetic(val value: Int) {
    @Throws(Throwable::class)
    operator fun plus(other: ThrowingArithmetic): ThrowingArithmetic = ThrowingArithmetic(value + other.value)

    @Throws(Throwable::class)
    operator fun unaryMinus(): ThrowingArithmetic = ThrowingArithmetic(-value)

    @Throws(Throwable::class)
    operator fun compareTo(other: ThrowingArithmetic): Int = value.compareTo(other.value)
}

interface ThrowingIndexed {
    @Throws(Throwable::class)
    operator fun get(index: Int): String
}

interface ThrowingIndexedWithSetter {
    @Throws(Throwable::class)
    operator fun get(index: Int): String

    operator fun set(index: Int, value: String)
}

interface ThrowingSetterIndexed {
    operator fun get(index: Int): String

    @Throws(Throwable::class)
    operator fun set(index: Int, value: String)
}
