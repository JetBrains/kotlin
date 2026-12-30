// ISSUE: KT-90257, KT-76589, KT-16471

fun nullableInt(x: Int?): String =
    when (x) {
        null -> "null"
        -1 -> "minus one"
        0 -> "zero"
        1 -> "one"
        else -> "else"
    }

fun nullableIntNoNullBranch(x: Int?): String =
    when (x) {
        Int.MIN_VALUE -> "min"
        0 -> "zero"
        Int.MAX_VALUE -> "max"
        else -> "else"
    }

fun nullableIntNoElse(x: Int?): String {
    var result = "none"
    when (x) {
        null -> result = "null"
        1 -> result = "one"
        2 -> result = "two"
    }
    return result
}

fun duplicatedNull(x: Int?): String =
    when (x) {
        null -> "null"
        1 -> "one"
        null -> "unreachable"
        1 -> "unreachable"
        2 -> "two"
        else -> "else"
    }

fun sharedNullBranch(x: Int?): String =
    when (x) {
        1, null -> "null or one"
        2 -> "two"
        3 -> "three"
        else -> "else"
    }

fun nullableChar(x: Char?): String =
    when (x) {
        null -> "null"
        'a' -> "a"
        'b' -> "b"
        '\uFFFF' -> "max"
        else -> "else"
    }

const val byteMin: Byte = Byte.MIN_VALUE
const val byteM1: Byte = -1
const val byte0: Byte = 0
const val byteMax: Byte = Byte.MAX_VALUE

fun nullableByte(x: Byte?): String =
    when (x) {
        null -> "null"
        byteMin -> "min"
        byteM1 -> "minus one"
        byte0 -> "zero"
        byteMax -> "max"
        else -> "else"
    }

fun nullableByteNoNullBranch(x: Byte?): String =
    when (x) {
        byteMin, byteM1 -> "negative"
        byte0 -> "zero"
        byteMax -> "max"
        else -> "else"
    }

fun nonNullByte(x: Byte): String =
    when (x) {
        byteMin -> "min"
        byteM1 -> "minus one"
        byte0 -> "zero"
        byteMax -> "max"
        else -> "else"
    }

const val shortMin: Short = Short.MIN_VALUE
const val shortM300: Short = -300
const val short0: Short = 0
const val shortMax: Short = Short.MAX_VALUE

fun nullableShort(x: Short?): String =
    when (x) {
        null -> "null"
        shortMin -> "min"
        shortM300 -> "minus 300"
        short0 -> "zero"
        shortMax -> "max"
        else -> "else"
    }

fun nullableShortNullBranchLast(x: Short?): String =
    when (x) {
        shortMin, shortM300 -> "negative"
        short0 -> "zero"
        null -> "null"
        shortMax -> "max"
        else -> "else"
    }

fun nonNullShort(x: Short): String =
    when (x) {
        shortMin -> "min"
        shortM300 -> "minus 300"
        short0 -> "zero"
        shortMax -> "max"
        else -> "else"
    }

fun safeCallLength(s: String?): String =
    when (s?.length) {
        null -> "null"
        0 -> "empty"
        1 -> "one"
        2 -> "two"
        else -> "long"
    }

fun check(actual: String, expected: String) {
    if (actual != expected) throw AssertionError("Expected '$expected', actual '$actual'")
}

fun box(): String {
    check(nullableInt(null), "null")
    check(nullableInt(-1), "minus one")
    check(nullableInt(0), "zero")
    check(nullableInt(1), "one")
    check(nullableInt(2), "else")

    check(nullableIntNoNullBranch(null), "else")
    check(nullableIntNoNullBranch(Int.MIN_VALUE), "min")
    check(nullableIntNoNullBranch(0), "zero")
    check(nullableIntNoNullBranch(Int.MAX_VALUE), "max")
    check(nullableIntNoNullBranch(42), "else")

    check(nullableIntNoElse(null), "null")
    check(nullableIntNoElse(1), "one")
    check(nullableIntNoElse(2), "two")
    check(nullableIntNoElse(3), "none")

    check(duplicatedNull(null), "null")
    check(duplicatedNull(1), "one")
    check(duplicatedNull(2), "two")
    check(duplicatedNull(3), "else")

    check(sharedNullBranch(null), "null or one")
    check(sharedNullBranch(1), "null or one")
    check(sharedNullBranch(2), "two")
    check(sharedNullBranch(3), "three")
    check(sharedNullBranch(4), "else")

    check(nullableChar(null), "null")
    check(nullableChar('a'), "a")
    check(nullableChar('b'), "b")
    check(nullableChar('\uFFFF'), "max")
    check(nullableChar('c'), "else")

    check(nullableByte(null), "null")
    check(nullableByte(Byte.MIN_VALUE), "min")
    check(nullableByte(-1), "minus one")
    check(nullableByte(0), "zero")
    check(nullableByte(Byte.MAX_VALUE), "max")
    check(nullableByte(1), "else")

    check(nullableByteNoNullBranch(null), "else")
    check(nullableByteNoNullBranch(Byte.MIN_VALUE), "negative")
    check(nullableByteNoNullBranch(-1), "negative")
    check(nullableByteNoNullBranch(0), "zero")
    check(nullableByteNoNullBranch(Byte.MAX_VALUE), "max")
    check(nullableByteNoNullBranch(-2), "else")

    check(nonNullByte(Byte.MIN_VALUE), "min")
    check(nonNullByte(-1), "minus one")
    check(nonNullByte(0), "zero")
    check(nonNullByte(Byte.MAX_VALUE), "max")
    check(nonNullByte(1), "else")

    check(nullableShort(null), "null")
    check(nullableShort(Short.MIN_VALUE), "min")
    check(nullableShort(-300), "minus 300")
    check(nullableShort(0), "zero")
    check(nullableShort(Short.MAX_VALUE), "max")
    check(nullableShort(-1), "else")

    check(nullableShortNullBranchLast(null), "null")
    check(nullableShortNullBranchLast(Short.MIN_VALUE), "negative")
    check(nullableShortNullBranchLast(-300), "negative")
    check(nullableShortNullBranchLast(0), "zero")
    check(nullableShortNullBranchLast(Short.MAX_VALUE), "max")
    check(nullableShortNullBranchLast(1), "else")

    check(nonNullShort(Short.MIN_VALUE), "min")
    check(nonNullShort(-300), "minus 300")
    check(nonNullShort(0), "zero")
    check(nonNullShort(Short.MAX_VALUE), "max")
    check(nonNullShort(-1), "else")

    check(safeCallLength(null), "null")
    check(safeCallLength(""), "empty")
    check(safeCallLength("a"), "one")
    check(safeCallLength("ab"), "two")
    check(safeCallLength("abc"), "long")

    return "OK"
}
