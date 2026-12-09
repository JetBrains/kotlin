fun <T> elvisLike(x: T, y: T & Any): T & Any = x ?: y

fun <T> (T & Any).receiver() {}

fun <T> typeArgument(list: List<T & Any>): Map<String, T & Any> = emptyMap()

fun <T> functionType(function: (T & Any) -> T & Any) {}

val <T> T.property: T & Any
    get() = this!!

class Container<T>(val value: T & Any) {
    fun member(): T & Any = value
}
