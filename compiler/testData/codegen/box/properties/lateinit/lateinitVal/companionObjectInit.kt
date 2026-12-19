// LANGUAGE: +LateinitVals

class WithCompanion {
    companion object {
        lateinit val value: String

        init {
            value = "OK"
        }
    }
}

fun box(): String = WithCompanion.value
