// LANGUAGE: +LateinitVals

enum class Mode {
    FIRST,
    SECOND {
        lateinit val own: String

        override fun describe(): String {
            own = "K"
            return own
        }
    };

    lateinit val shared: String

    open fun describe(): String = shared
}

fun box(): String {
    Mode.FIRST.shared = "O"
    return Mode.FIRST.describe() + Mode.SECOND.describe()
}
