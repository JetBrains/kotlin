// LANGUAGE: +LateinitVals
// WITH_STDLIB

open class Base<T> {
    lateinit val value: T

    fun read(): T = value
}

class WithString : Base<String>()

class WithNullableInt : Base<Int?>()

class WithList : Base<List<String>>()

fun box(): String {
    val withString = WithString()
    withString.value = "text"
    if (withString.read() != "text") return "FAIL string: ${withString.read()}"

    val withNullableInt = WithNullableInt()
    withNullableInt.value = null
    if (withNullableInt.read() != null) return "FAIL nullable int: ${withNullableInt.read()}"

    val withList = WithList()
    withList.value = listOf("O", "K")
    return withList.read().joinToString("")
}
