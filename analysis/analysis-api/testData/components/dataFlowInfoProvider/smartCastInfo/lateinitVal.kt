// LANGUAGE: +LateinitVals
lateinit val value: Any

fun usage() {
    if (value is String) {
        <expr>value</expr>
    }
}
