// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92162

fun test() {
    var a: Any?
    a = 42
    class Local(x: Any) {
        constructor() : this(<expr>a</expr>) {
            a = 1
        }
    }
}
