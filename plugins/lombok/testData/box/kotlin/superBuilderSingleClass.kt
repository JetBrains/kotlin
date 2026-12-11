// ISSUE: KT-86149

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

// No hierarchy at all: `@SuperBuilder` on a lone final class builds like `@Builder`, only with the
// self-typed `XBuilder<C, B>` and the `XBuilderImpl` behind it.
@SuperBuilder
class Point(val x: Int, val y: Int, val label: String?)

@SuperBuilder
open class OpenPoint(val x: Int)

@lombok.SuperBuilder
class FromMainPackage(val value: String)

fun box(): String {
    val builder: Point.PointBuilder<*, *> = Point.builder()
    val point: Point = builder.x(1).y(2).label("p").build()
    assertEquals(1, point.x)
    assertEquals(2, point.y)
    assertEquals("p", point.label)

    val noLabel = Point.builder().y(5).x(4).label(null).build()
    assertEquals(4, noLabel.x)
    assertEquals(5, noLabel.y)
    assertEquals(null, noLabel.label)

    assertEquals(7, OpenPoint.builder().x(7).build().x)
    assertEquals("v", FromMainPackage.builder().value("v").build().value)

    return "OK"
}
