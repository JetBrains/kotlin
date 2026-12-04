// LANGUAGE: +LateinitVals

class Holder {
    lateinit val value: String
        private set

    fun initialize() {
        value = "OK"
    }
}

fun box(): String {
    val holder = Holder()
    holder.initialize()
    return holder.value
}
