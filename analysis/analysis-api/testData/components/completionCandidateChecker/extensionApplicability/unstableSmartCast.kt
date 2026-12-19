class A

class Holder {
    var x: Any = A()
}

fun A.onA() {}
fun Any.onAny() {}

fun test(holder: Holder) {
    if (holder.x is A) {
        holder.x.<caret>
    }
}
