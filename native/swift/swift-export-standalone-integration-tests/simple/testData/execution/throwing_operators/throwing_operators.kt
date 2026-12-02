// KIND: STANDALONE
// MODULE: ThrowingOperators
// FILE: throwing_operators.kt

class ThrowingGetter(val size: Int) {
    @Throws(Throwable::class)
    operator fun get(index: Int): String =
        if (index in 0 until size) "item$index" else throw IndexOutOfBoundsException("$index")
}

class ThrowingGetterWithSetter {
    private val items = mutableMapOf<Int, String>()

    @Throws(Throwable::class)
    operator fun get(index: Int): String = items[index] ?: throw NoSuchElementException("$index")

    operator fun set(index: Int, value: String) {
        items[index] = value
    }
}

class ThrowingSetter {
    private val items = mutableMapOf<Int, String>()

    operator fun get(index: Int): String = items[index] ?: ""

    @Throws(Throwable::class)
    operator fun set(index: Int, value: String) {
        require(value.isNotEmpty())
        items[index] = value
    }
}

class ThrowingArithmetic(val value: Int) {
    @Throws(Throwable::class)
    operator fun plus(other: ThrowingArithmetic): ThrowingArithmetic {
        val sum = value.toLong() + other.value
        if (sum !in Int.MIN_VALUE..Int.MAX_VALUE) throw ArithmeticException("overflow")
        return ThrowingArithmetic(sum.toInt())
    }

    @Throws(Throwable::class)
    operator fun unaryMinus(): ThrowingArithmetic {
        if (value == Int.MIN_VALUE) throw ArithmeticException("overflow")
        return ThrowingArithmetic(-value)
    }

    @Throws(Throwable::class)
    operator fun compareTo(other: ThrowingArithmetic): Int {
        require(other.value >= 0) { "negative values are incomparable" }
        return value.compareTo(other.value)
    }
}

interface ThrowingDefaultIndexed {
    @Throws(Throwable::class)
    operator fun get(index: Int): String =
        if (index >= 0) "default$index" else throw IndexOutOfBoundsException("$index")

    operator fun set(index: Int, value: String) {}
}

class ThrowingDefaultIndexedImpl : ThrowingDefaultIndexed
