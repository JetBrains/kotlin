// ISSUE: KT-86149

// FILE: Vehicles.kt

import lombok.experimental.SuperBuilder

@SuperBuilder(toBuilder = true)
open class Vehicle(val make: String, val model: String)

@SuperBuilder(toBuilder = true)
class Car(make: String, model: String, val numberOfDoors: Int) : Vehicle(make, model)

// FILE: JavaUser.java

// The Kotlin-generated builders are seen from Java just as Lombok's own would be: a static `builder()`,
// self-typed setters and the `CarBuilder<?, ?>` wildcard type.
public class JavaUser {
    public static Car makeCar() {
        Car.CarBuilder<?, ?> builder = Car.builder();
        return builder.make("Ford").numberOfDoors(4).model("Fiesta").build();
    }

    public static Vehicle makeVehicle() {
        Vehicle.VehicleBuilder<?, ?> builder = Car.builder().numberOfDoors(2);
        return builder.make("Opel").model("Corsa").build();
    }

    public static Car repaint(Car car) {
        return car.toBuilder().model("Focus").build();
    }
}

// FILE: main.kt

import kotlin.test.assertEquals

fun box(): String {
    val car = JavaUser.makeCar()
    assertEquals("Ford", car.make)
    assertEquals("Fiesta", car.model)
    assertEquals(4, car.numberOfDoors)

    val vehicle = JavaUser.makeVehicle()
    assertEquals<Class<*>>(Car::class.java, vehicle.javaClass)
    assertEquals("Opel", vehicle.make)
    assertEquals(2, (vehicle as Car).numberOfDoors)

    val repainted = JavaUser.repaint(car)
    assertEquals("Focus", repainted.model)
    assertEquals(4, repainted.numberOfDoors)

    return "OK"
}
