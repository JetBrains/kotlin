// LANGUAGE: +CompanionBlocks
// MODULE: main
// FILE: sample/Test.kt
package sample

data class Vector(val x: Double, val y: Double) {
    companion object {
        val ZeroObject: Vector get() = Vector(0.0, 0.0)
    }
    companion {
        val ZeroBlock: Vector get() = Vector(0.0, 0.0)
    }
}

val Vector.Companion.UnitXObjectExtension get() = Vector(1.0, 0.0)

companion val Vector.UnitXExtension get() = Vector(1.0, 0.0)

/**
 * - [Vector.ZeroObject]
 * - [Vector.Companion.ZeroObject]
 * - [Vector.ZeroBlock]
 * - [Vector.Companion.ZeroBlock] is unresolved
 * - [Vector.UnitXObjectExtension]
 * - [Vector.UnitXExtension]
 * - [Vector.Companion.UnitXObjectExtension]
 * - [Vector.Companion.UnitXExtension] is unresolved
 */
val usage = 0
