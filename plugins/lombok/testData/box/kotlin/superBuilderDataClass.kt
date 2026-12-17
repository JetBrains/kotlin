// ISSUE: KT-86149
// FIR_DUMP

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

@SuperBuilder
open class Entity(open val id: Long)

// A data class can't be open, but it can be the leaf of a hierarchy. All of its primary constructor parameters
// are properties, so the one shared with the parent overrides it.
@SuperBuilder
data class User(override val id: Long, val name: String, val email: String) : Entity(id)

@SuperBuilder(toBuilder = true)
data class Standalone(val x: Int, val y: String)

fun box(): String {
    val user = User.builder().id(1L).name("Ann").email("ann@example.com").build()
    assertEquals(1L, user.id)
    assertEquals("Ann", user.name)
    assertEquals(User(1L, "Ann", "ann@example.com"), user)

    val standalone = Standalone.builder().x(1).y("y").build()
    assertEquals(Standalone(1, "y"), standalone)
    assertEquals(Standalone(2, "y"), standalone.toBuilder().x(2).build())
    assertEquals(standalone.copy(y = "z"), standalone.toBuilder().y("z").build())

    return "OK"
}
