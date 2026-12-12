// ISSUE: KT-86149
// DUMP_IR

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

// A Kotlin builder builds out of the primary constructor, so the child repeats the parent's parameters
// and passes them up: the child builder inherits the parent setters and adds its own.
@SuperBuilder
open class Vehicle(val make: String, val model: String)

@SuperBuilder
class Car(make: String, model: String, val numberOfDoors: Int) : Vehicle(make, model)

fun box(): String {
    val car = Car.builder().numberOfDoors(4).make("Ford").model("Fiesta").build()
    assertEquals(4, car.numberOfDoors)
    assertEquals("Ford", car.make)
    assertEquals("Fiesta", car.model)

    // A parent setter returns the self type `B`, so a child setter can follow it.
    val car2 = Car.builder().make("Opel").numberOfDoors(2).model("Corsa").build()
    assertEquals("Opel", car2.make)
    assertEquals("Corsa", car2.model)
    assertEquals(2, car2.numberOfDoors)

    val vehicle = Vehicle.builder().make("VW").model("Golf").build()
    assertEquals("VW", vehicle.make)
    assertEquals("Golf", vehicle.model)
    assertEquals<Class<*>>(Vehicle::class.java, vehicle.javaClass)

    return "OK"
}
