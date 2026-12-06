// IGNORE_STANDALONE
// Standalone mode doesn't provide PSI for declarations from binary libraries
// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: lib.kt
package lib

@Target(AnnotationTarget.TYPE)
annotation class TypeAnno

abstract class AnyBounds<H : Any?, A : @TypeAnno Any?> where H : Comparable<H> {
    abstract fun <T> nullableAnyBoundBeforeInterface(t: T) where T : Any?, T : Comparable<T>
}

// MODULE: main(lib)
// FILE: main.kt
import lib.AnyBounds

fun test(bounds: Any<caret>Bounds<String, Int>) {}
