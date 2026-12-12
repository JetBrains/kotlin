// LANGUAGE: +LateinitVals

class Holder {
    lateinit val absent: String?
    lateinit val present: String?
}

fun box(): String {
    val holder = Holder()
    holder.absent = null
    holder.present = "OK"
    if (holder.absent != null) return "FAIL: ${holder.absent}"
    return holder.present ?: "FAIL: null"
}
