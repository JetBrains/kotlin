// DUMP_IR
// ISSUE: KT-90822
import lombok.Builder

@Builder
class Circle {

    var radius: Int = 0

    var diameter: Int
        get() = radius * 2
        set(value) { radius = value / 2 }

    var isPoint: Boolean
        get() = radius == 0
        set(value) { radius = if (value) 0 else radius }

    fun describe(): String {
        return "$radius $diameter $isPoint"
    }
}

fun box(): String {
    val circle = Circle.builder().diameter(4).radius(1).isPoint(false).build()
    val result = circle.describe()
    return when (result) {
        "2 4 false" -> "OK"
        else -> "Fail: $result"
    }
}
