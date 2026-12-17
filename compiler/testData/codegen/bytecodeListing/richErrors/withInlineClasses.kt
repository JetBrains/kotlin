// LANGUAGE: +RichErrors

inline value class IC(val value: Int) {
    fun none() {}
    fun inlineClass(x: IC) {}
    fun unionType(x: Int | RichError) {}
    fun both(x: Int | RichError, y: IC) {}
}

fun unionType(x: Int | RichError) {}
fun both(x: Int | RichError, y: IC) {}
fun bothNullable(x: Int? | RichError, y: IC?) {}
