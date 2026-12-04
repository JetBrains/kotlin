// LANGUAGE: +LateinitVals

interface Registry {
    companion object {
        lateinit val value: String
    }
}

fun box(): String {
    Registry.value = "OK"
    return Registry.value
}
