// LANGUAGE: +RichErrors
error class E

fun x(): Int {
    val local: <expr>String</expr> | E = ""
    return 1
}
