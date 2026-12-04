private fun newException(): Throwable = Exception()

fun test() {
    try {
    } catch (e: Throwable = <expr>newException()</expr>) {
    }
}
