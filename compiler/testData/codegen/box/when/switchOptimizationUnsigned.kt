// WITH_STDLIB
// ISSUE: KT-36839, KT-90257

fun uintLarge(x: UInt): String =
    when (x) {
        0u -> "0"
        1u -> "1"
        2147483648u -> "2^31"
        0xFFFFFFFFu -> "max"
        else -> "else"
    }

fun nullableUInt(x: UInt?): String =
    when (x) {
        null -> "null"
        1u -> "1"
        2147483648u -> "2^31"
        0xFFFFFFFFu -> "max"
        else -> "else"
    }

fun nullableUIntWithoutNullBranch(x: UInt?): String =
    when (x) {
        1u -> "1"
        2u -> "2"
        0xFFFFFFFFu -> "max"
        else -> "else"
    }

fun ubyte(x: UByte): String =
    when (x) {
        0.toUByte() -> "0"
        127.toUByte() -> "127"
        128.toUByte() -> "128"
        255.toUByte() -> "max"
        else -> "else"
    }

fun nullableUByte(x: UByte?): String =
    when (x) {
        null -> "null"
        1.toUByte() -> "1"
        128.toUByte() -> "128"
        255.toUByte() -> "max"
        else -> "else"
    }

fun ushort(x: UShort): String =
    when (x) {
        0.toUShort() -> "0"
        32768.toUShort() -> "32768"
        65535.toUShort() -> "max"
        else -> "else"
    }

fun nullableUShort(x: UShort?): String =
    when (x) {
        1.toUShort() -> "1"
        null -> "null"
        32768.toUShort(), 65535.toUShort() -> "big"
        else -> "else"
    }

fun ulong(x: ULong?): String =
    when (x) {
        null -> "null"
        1uL -> "1"
        ULong.MAX_VALUE -> "max"
        else -> "else"
    }

fun check(actual: String, expected: String) {
    if (actual != expected) throw AssertionError("Expected '$expected', actual '$actual'")
}

fun box(): String {
    check(uintLarge(0u), "0")
    check(uintLarge(1u), "1")
    check(uintLarge(2147483648u), "2^31")
    check(uintLarge(UInt.MAX_VALUE), "max")
    check(uintLarge(2147483647u), "else")

    check(nullableUInt(null), "null")
    check(nullableUInt(1u), "1")
    check(nullableUInt(2147483648u), "2^31")
    check(nullableUInt(UInt.MAX_VALUE), "max")
    check(nullableUInt(2u), "else")

    check(nullableUIntWithoutNullBranch(null), "else")
    check(nullableUIntWithoutNullBranch(1u), "1")
    check(nullableUIntWithoutNullBranch(2u), "2")
    check(nullableUIntWithoutNullBranch(UInt.MAX_VALUE), "max")
    check(nullableUIntWithoutNullBranch(3u), "else")

    check(ubyte(0u), "0")
    check(ubyte(127u), "127")
    check(ubyte(128u), "128")
    check(ubyte(UByte.MAX_VALUE), "max")
    check(ubyte(1u), "else")

    check(nullableUByte(null), "null")
    check(nullableUByte(1u), "1")
    check(nullableUByte(128u), "128")
    check(nullableUByte(UByte.MAX_VALUE), "max")
    check(nullableUByte(2u), "else")

    check(ushort(0u), "0")
    check(ushort(32768u), "32768")
    check(ushort(UShort.MAX_VALUE), "max")
    check(ushort(1u), "else")

    check(nullableUShort(null), "null")
    check(nullableUShort(1u), "1")
    check(nullableUShort(32768u), "big")
    check(nullableUShort(UShort.MAX_VALUE), "big")
    check(nullableUShort(2u), "else")

    check(ulong(null), "null")
    check(ulong(1uL), "1")
    check(ulong(ULong.MAX_VALUE), "max")
    check(ulong(2uL), "else")

    return "OK"
}
