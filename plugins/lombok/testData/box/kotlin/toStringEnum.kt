// ISSUE: KT-86023
// IGNORE_BACKEND: JVM
// still fails on assertions: Planet(mass=small, radius=tiny) instead of Planet.MERCURY(mass=small, radius=tiny), and so on
// FIR_DUMP

import kotlin.test.*
import lombok.*

@ToString
enum class Planet(val mass: String, val radius: String) {
    MERCURY("small", "tiny"),
    VENUS("medium", "small"),
}

@ToString
enum class Direction {
    NORTH, SOUTH, EAST, WEST
}

@ToString
enum class Status(val code: Int, @ToString.Exclude val secret: String) {
    ACTIVE(1, "a"),
    INACTIVE(0, "i"),
}

@ToString(includeFieldNames = false)
enum class Size(val value: Int) {
    SMALL(1), LARGE(2)
}

@ToString(onlyExplicitlyIncluded = true)
enum class Priority(@ToString.Include val label: String, val level: Int) {
    HIGH("high", 3), LOW("low", 1)
}

fun box(): String {
    assertEquals("Planet.MERCURY(mass=small, radius=tiny)", Planet.MERCURY.toString())
    assertEquals("Planet.VENUS(mass=medium, radius=small)", Planet.VENUS.toString())
    assertEquals("Direction.NORTH()", Direction.NORTH.toString())
    assertEquals("Direction.WEST()", Direction.WEST.toString())
    assertEquals("Status.ACTIVE(code=1)", Status.ACTIVE.toString())
    assertEquals("Status.INACTIVE(code=0)", Status.INACTIVE.toString())
    assertEquals("Size.SMALL(1)", Size.SMALL.toString())
    assertEquals("Size.LARGE(2)", Size.LARGE.toString())
    assertEquals("Priority.HIGH(label=high)", Priority.HIGH.toString())
    assertEquals("Priority.LOW(label=low)", Priority.LOW.toString())
    return "OK"
}
