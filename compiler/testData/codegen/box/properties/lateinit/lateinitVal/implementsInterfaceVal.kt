// LANGUAGE: +LateinitVals

interface Named {
    val value: String
}

class Implementation : Named {
    override lateinit val value: String
}

fun box(): String {
    val implementation = Implementation()
    implementation.value = "OK"
    val named: Named = implementation
    return named.value
}
