// LANGUAGE: +LateinitVals

class Holder {
    lateinit val number: Int
    lateinit val flag: Boolean
    lateinit val letter: Char
    lateinit val big: Long
    lateinit val fraction: Double
}

fun box(): String {
    val holder = Holder()
    holder.number = 42
    holder.flag = true
    holder.letter = 'K'
    holder.big = 1L shl 40
    holder.fraction = 0.5

    if (holder.number != 42) return "FAIL number: ${holder.number}"
    if (!holder.flag) return "FAIL flag"
    if (holder.letter != 'K') return "FAIL letter: ${holder.letter}"
    if (holder.big != 1L shl 40) return "FAIL big: ${holder.big}"
    if (holder.fraction != 0.5) return "FAIL fraction: ${holder.fraction}"
    return "OK"
}
