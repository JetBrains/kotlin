sealed interface Shape

object Point : Shape
data object Origin : Shape
class Circle(val radius: Int) : Shape

fun test(shape: Shape) {
    <caret>when (shape) {
        Point -> {}
    }
}
