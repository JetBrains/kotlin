// LANGUAGE: +LateinitVals

class Holder {
    lateinit val value: String
}

fun initialize(holder: Holder) {
    holder.value = "OK"
}

fun box(): String {
    val holder = Holder()
    initialize(holder)
    return holder.value
}
