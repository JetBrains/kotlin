// LANGUAGE: +LateinitVals

class Holder {
    lateinit val flag: Boolean
    lateinit val letter: Char
    lateinit val tiny: Byte
    lateinit val small: Short
    lateinit val number: Int
    lateinit val big: Long
    lateinit val single: Float
    lateinit val fraction: Double
}

fun box(): String {
    val holder = Holder()
    holder.flag = true
    holder.letter = 'K'
    holder.tiny = 7
    holder.small = 300
    holder.number = 42
    holder.big = 1L shl 40
    holder.single = 1.5f
    holder.fraction = 0.5

    if (!holder.flag) return "FAIL flag"
    if (holder.letter != 'K') return "FAIL letter: ${holder.letter}"
    if (holder.tiny != 7.toByte()) return "FAIL tiny: ${holder.tiny}"
    if (holder.small != 300.toShort()) return "FAIL small: ${holder.small}"
    if (holder.number != 42) return "FAIL number: ${holder.number}"
    if (holder.big != 1L shl 40) return "FAIL big: ${holder.big}"
    if (holder.single != 1.5f) return "FAIL single: ${holder.single}"
    if (holder.fraction != 0.5) return "FAIL fraction: ${holder.fraction}"
    return "OK"
}
