/*
 * Copyright 2010-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

// NATIVE_STANDALONE
// DISABLE_NATIVE: optimizationMode=OPT && cacheMode=STATIC_PER_FILE_EVERYWHERE
// DISABLE_NATIVE: optimizationMode=OPT && cacheMode=STATIC_USE_HEADERS_EVERYWHERE

// MODULE: shapes
// FILE: shapes.kt
package shapes

interface Shape {
    fun area(): Int
}

class Circle(val r: Int) : Shape {
    override fun area() = r * r
}

class Square(val a: Int) : Shape {
    override fun area() = a * a
}

// MODULE: impl(shapes)
// FILE: impl.kt
package impl

import shapes.Shape

class Triangle(val b: Int, val h: Int) : Shape {
    override fun area() = b * h / 2
}

// MODULE: main(shapes, impl)
// FILE: main.kt
import impl.Triangle
import shapes.Circle
import shapes.Shape
import shapes.Square

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class Hexagon(val a: Int) : Shape {
    override fun area() = 3 * a * a
}

// The shape of a devirtualized polymorphic call: a cascade of type checks with the
// call dispatched in each branch. The checked classes live in two cached libraries
// and in the module being compiled.
private fun area(x: Any): Int = when (x) {
    is Circle -> x.area()
    is Square -> x.area()
    is Triangle -> x.area()
    is Hexagon -> x.area()
    is Shape -> x.area()
    else -> 0
}

fun box(): String {
    val shapes = listOf<Any>(Circle(2), Square(3), Triangle(4, 5), Hexagon(2))
    assertEquals(listOf(4, 9, 10, 12), shapes.map { area(it) })

    assertTrue(shapes.all { it is Shape })
    assertFalse(shapes[0] is Square || shapes[0] is Triangle || shapes[0] is Hexagon)
    assertTrue(shapes[2] is Shape && shapes[2] !is Circle)

    return "OK"
}
