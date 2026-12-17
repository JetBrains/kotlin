// ISSUE: KT-86149

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

// Both builders get an `id` field with a default flag for it.
@SuperBuilder
open class Entity(open val id: Long = 0)

@SuperBuilder
class User(override val id: Long = 5, val name: String) : Entity(id)

fun box(): String {
    assertEquals(0L, Entity.builder().build().id)
    assertEquals(5L, User.builder().name("Ann").build().id)
    assertEquals(7L, User.builder().id(7).name("Bob").build().id)
    return "OK"
}
