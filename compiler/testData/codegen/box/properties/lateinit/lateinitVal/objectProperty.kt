// LANGUAGE: +LateinitVals

object Registry {
    lateinit val value: String
}

class WithCompanion {
    companion object {
        lateinit val value: String
    }
}

fun box(): String {
    Registry.value = "O"
    WithCompanion.value = "K"
    return Registry.value + WithCompanion.value
}
