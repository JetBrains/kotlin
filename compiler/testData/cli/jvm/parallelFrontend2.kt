package test

const val PI_APPROXIMATION = 3.14

class Square(val side: Double) : Shape {
    override fun area() = side * side
}

fun Double.format() = "area: " + this
