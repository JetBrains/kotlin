// LANGUAGE: +RichErrors
error class E

fun test(x: String | E) {
    if (x is NonError) {
        <expr>x</expr>
    }
}
