// ISSUE: KT-76589, KT-90257

const val byteM1: Byte = -1
const val byte0: Byte = 0
const val byte1: Byte = 1

fun nullableByte(b: Byte?): String =
    when (b) {
        null -> "null"
        byteM1 -> "-1"
        byte0 -> "0"
        byte1 -> "1"
        else -> "else"
    }

fun nullableByteWithoutNullBranch(b: Byte?): String =
    when (b) {
        byteM1, byte0 -> "-1 or 0"
        byte1 -> "1"
        else -> "else"
    }

const val short1: Short = 1
const val short2: Short = 2
const val short3: Short = 3

fun nullableShort(s: Short?): String =
    when (s) {
        short1 -> "1"
        short2 -> "2"
        short3 -> "3"
        else -> "else"
    }

fun nullableShortWithNullBranch(s: Short?): String =
    when (s) {
        short1 -> "1"
        null -> "null"
        short2, short3 -> "2 or 3"
        else -> "else"
    }

// 4 TABLESWITCH
// 0 LOOKUPSWITCH
// 4 IFNULL
// 2 byteValue
// 2 shortValue
// 0 IF_ICMPNE
// 0 areEqual
