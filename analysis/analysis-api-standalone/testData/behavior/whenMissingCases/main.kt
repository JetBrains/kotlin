enum class Direction {
    NORTH, SOUTH
}

sealed interface Shape

object Point : Shape
class Circle<T>(val radius: T) : Shape

fun test(direction: Direction?, shape: Shape, flag: Boolean, value: Any) {
    when (direction) {
        Direction.NORTH -> {}
    }

    when (shape) {
    }

    when (flag) {
        true -> {}
    }

    when (value) {
        is String -> {}
    }
}
