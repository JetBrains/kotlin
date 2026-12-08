// CHECK_LOCAL_SYMBOL_ID_RESTORATION
// LANGUAGE: +RichErrors
error class E

fun x(): Int {
    val local: <expr>String</expr> | E = ""
    return 1
}
