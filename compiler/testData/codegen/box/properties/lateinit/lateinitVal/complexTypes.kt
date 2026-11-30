// LANGUAGE: +LateinitVals
// WITH_STDLIB

interface Shape {
    fun describe(): String
}

data class Point(val x: Int, val y: Int)

enum class Color { RED, GREEN }

class Holder {
    lateinit val list: List<Map<String, Int>>
    lateinit val array: Array<IntArray>
    lateinit val primitiveArray: IntArray
    lateinit val function: (Int) -> String
    lateinit val pair: Pair<String, Int?>
    lateinit val point: Point
    lateinit val color: Color
    lateinit val shape: Shape
    lateinit val any: Any
}

fun box(): String {
    val holder = Holder()
    holder.list = listOf(mapOf("one" to 1), mapOf("two" to 2))
    holder.array = arrayOf(intArrayOf(1, 2), intArrayOf(3))
    holder.primitiveArray = intArrayOf(4, 5)
    holder.function = { "value $it" }
    holder.pair = "first" to null
    holder.point = Point(1, 2)
    holder.color = Color.GREEN
    holder.shape = object : Shape {
        override fun describe(): String = "shape"
    }
    holder.any = Point(3, 4)

    if (holder.list != listOf(mapOf("one" to 1), mapOf("two" to 2))) return "FAIL list: ${holder.list}"
    if (holder.array[0][1] != 2 || holder.array[1][0] != 3) return "FAIL array"
    if (holder.primitiveArray[1] != 5) return "FAIL primitiveArray: ${holder.primitiveArray[1]}"
    if (holder.function(7) != "value 7") return "FAIL function: ${holder.function(7)}"
    if (holder.pair != Pair("first", null)) return "FAIL pair: ${holder.pair}"
    if (holder.point != Point(1, 2)) return "FAIL point: ${holder.point}"
    if (holder.color != Color.GREEN) return "FAIL color: ${holder.color}"
    if (holder.shape.describe() != "shape") return "FAIL shape: ${holder.shape.describe()}"
    if (holder.any != Point(3, 4)) return "FAIL any: ${holder.any}"
    return "OK"
}
