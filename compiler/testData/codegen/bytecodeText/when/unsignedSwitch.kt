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
        2u -> "2"
        0xFFFFFFFFu -> "max"
        else -> "else"
    }

fun nullableUIntWithoutNullBranch(x: UInt?): String =
    when (x) {
        1u -> "1"
        2u -> "2"
        3u -> "3"
        else -> "else"
    }

fun ubyte(x: UByte): String =
    when (x) {
        0.toUByte() -> "0"
        1.toUByte() -> "1"
        255.toUByte() -> "max"
        else -> "else"
    }

fun nullableUByte(x: UByte?): String =
    when (x) {
        null -> "null"
        1.toUByte() -> "1"
        2.toUByte() -> "2"
        255.toUByte() -> "max"
        else -> "else"
    }

fun ushort(x: UShort): String =
    when (x) {
        0.toUShort() -> "0"
        1.toUShort() -> "1"
        65535.toUShort() -> "max"
        else -> "else"
    }

fun nullableUShort(x: UShort?): String =
    when (x) {
        1.toUShort() -> "1"
        null -> "null"
        2.toUShort(), 65535.toUShort() -> "2 or max"
        else -> "else"
    }

// 7 SWITCH
// 0 IF_ICMP
// 4 IFNULL
// 2 UInt.unbox-impl
// 1 UByte.unbox-impl
// 1 UShort.unbox-impl
