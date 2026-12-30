// ISSUE: KT-76589

const val byte0: Byte = 0
const val byte40: Byte = 40
const val byte80: Byte = 80

fun sparseByte(b: Byte): String =
    when (b) {
        byte0 -> "Byte_0"
        byte40 -> "Byte_40"
        byte80 -> "Byte_80"
        else -> "Byte_else"
    }

const val short20: Short = 20
const val short60: Short = 60
const val short100: Short = 100

fun sparseShort(s: Short): String =
    when (s) {
        short20 -> "Short_20"
        short60 -> "Short_60"
        short100 -> "Short_100"
        else -> "Short_else"
    }

fun denseByte(b: Byte): String =
    when (b) {
        (-2).toByte() -> "-2"
        (-1).toByte() -> "-1"
        0.toByte() -> "0"
        1.toByte() -> "1"
        else -> "else"
    }

fun denseShort(s: Short): String =
    when (s) {
        (-301).toShort() -> "-301"
        (-300).toShort() -> "-300"
        (-299).toShort() -> "-299"
        else -> "else"
    }

// 2 TABLESWITCH
// 2 LOOKUPSWITCH
// 0 IF_ICMPNE
// 0 IFNE
