// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtClass
// MAIN_FILE_NAME: AnyBounds
// RENDER_TYPE_REFERENCES
// IGNORE_STANDALONE
// The stubs lose the `Any?` bounds, so the function doesn't match its FIR from metadata

package test

@Target(AnnotationTarget.TYPE)
annotation class TypeAnno

abstract class AnyBounds<H : Any?, A : @TypeAnno Any?> where H : Comparable<H> {
    abstract fun <T> nullableAnyBoundBeforeInterface(t: T) where T : Any?, T : Comparable<T>
}
