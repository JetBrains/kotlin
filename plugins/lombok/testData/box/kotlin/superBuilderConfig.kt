// ISSUE: KT-86149

// FILE: main.kt

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

@SuperBuilder
open class Vehicle(val make: String, val model: String)

@SuperBuilder
class Car(make: String, model: String, val numberOfDoors: Int) : Vehicle(make, model)

fun box(): String {
    val vehicleBuilder: Vehicle.SpecialVehicleSuperBuilder<*, *> = Vehicle.builder()
    val carSuperBuilder: Car.SpecialCarSuperBuilder<*, *> = Car.builder()

    val vehicle: Vehicle = vehicleBuilder.make("Ford").model("Fiesta").build()
    assertEquals("Ford", vehicle.make)

    val carSuperBuilder2: Car.SpecialCarSuperBuilder<*, *> = carSuperBuilder.numberOfDoors(4).make("Ford").model("Fiesta")
    val car: Car = carSuperBuilder2.build()
    assertEquals(4, car.numberOfDoors)
    assertEquals("Fiesta", car.model)

    return "OK"
}

// FILE: lombok.config
lombok.builder.className=Special*SuperBuilder
