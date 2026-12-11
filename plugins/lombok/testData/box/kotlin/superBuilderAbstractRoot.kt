// ISSUE: KT-86149

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

// Unlike `@Builder`, `@SuperBuilder` is fine on an abstract class: it gets an abstract `ShapeBuilder<C, B>`
// (and no static `builder()`), which the concrete subclasses' builders extend.
@SuperBuilder
abstract class Shape(val name: String) {
    abstract fun area(): Double
}

@SuperBuilder
class Rectangle(name: String, val width: Double, val height: Double) : Shape(name) {
    override fun area(): Double = width * height
}

@SuperBuilder
class Square(name: String, val side: Double) : Shape(name) {
    override fun area(): Double = side * side
}

// An abstract class in the middle of a hierarchy.
@SuperBuilder
open class Animal(val name: String)

@SuperBuilder
abstract class Pet(name: String, val owner: String) : Animal(name)

@SuperBuilder
class Dog(name: String, owner: String, val breed: String) : Pet(name, owner)

fun box(): String {
    val rectangle = Rectangle.builder().name("rect").width(2.0).height(3.0).build()
    assertEquals("rect", rectangle.name)
    assertEquals(6.0, rectangle.area())

    val shape: Shape = Square.builder().side(4.0).name("square").build()
    assertEquals("square", shape.name)
    assertEquals(16.0, shape.area())

    val dog = Dog.builder().breed("corgi").owner("Ann").name("Rex").build()
    assertEquals("Rex", dog.name)
    assertEquals("Ann", dog.owner)
    assertEquals("corgi", dog.breed)

    val animal = Animal.builder().name("Tom").build()
    assertEquals("Tom", animal.name)

    return "OK"
}
