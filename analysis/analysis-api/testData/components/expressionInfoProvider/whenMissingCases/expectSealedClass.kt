// LANGUAGE: +MultiPlatformProjects
// TARGET_PLATFORM: Common

expect sealed class Shape()

class Circle : Shape()
object Point : Shape()

fun test(shape: Shape) {
    <caret>when (shape) {
        is Circle -> {}
    }
}
