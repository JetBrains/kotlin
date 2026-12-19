package corpus

abstract class LaterSource<T> : Source<T>, AbstractMutableCollection<T>() {
    override fun accept(value: T, other: T): Boolean = false
    override val current: T get() = next()
    override var slot: T
        get() = next()
        set(value) {}
    override val size: Int get() = 0
    override fun add(element: T): Boolean = false
    override fun iterator(): MutableIterator<T> = throw UnsupportedOperationException()
}

class EarlierUser : StringSource() {
    override fun accept(value: String, other: String): Boolean = true
}
