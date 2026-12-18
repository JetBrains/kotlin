class Holder<A>(val first: A, val second: Int) {
    operator fun component1(): A = first
    operator fun component2(): Int = second
}

class Box<in T>(value: T) {
    val (item: T, tag) = Holder(value, 0)
}
