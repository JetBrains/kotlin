// ISSUE: KT-86149

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

// A constructor parameter declared without `val` is still a builder field, as for `@Builder`,
// when no builder of a superclass provides a field of that name.
@SuperBuilder
open class Point(x: Int, val y: Int) {
    val <!BUILDER_PROPERTY_NOT_INCLUDED!>sum<!>: Int = x + y
}

@SuperBuilder
class Point3D(x: Int, y: Int, z: Int) : Point(x, y + z)

fun box(): String {
    val point = Point.builder().x(1).y(2).build()
    assertEquals(2, point.y)
    assertEquals(3, point.sum)

    // `x` and `y` come from the parent builder, `z` is a field of the child builder.
    val point3D = Point3D.builder().x(1).y(2).z(3).build()
    assertEquals(5, point3D.y)
    assertEquals(6, point3D.sum)

    return "OK"
}
