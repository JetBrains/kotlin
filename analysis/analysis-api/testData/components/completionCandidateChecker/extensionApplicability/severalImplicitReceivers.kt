class A
class B
class C

fun A.onA() {}
fun B.onB() {}
fun C.onC() {}

fun <T> withReceiver(receiver: T, block: T.() -> Unit) {}

fun test(a: A, b: B) {
    withReceiver(a) {
        withReceiver(b) {
            <caret>
        }
    }
}
