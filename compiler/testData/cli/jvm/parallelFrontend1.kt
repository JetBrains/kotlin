package test

interface Shape {
    fun area(): Double
}

class Circle(val radius: Double) : Shape {
    override fun area() = PI_APPROXIMATION * radius * radius
}

fun describe(shape: Shape) = shape.area().format()
