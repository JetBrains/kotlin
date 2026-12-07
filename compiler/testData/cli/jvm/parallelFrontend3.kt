package test

fun shapes() = listOf(Circle(1.0), Square(2.0))

fun main() {
    for (shape in shapes()) {
        println(describe(shape))
    }
}
