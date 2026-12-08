// EMIT_JVM_TYPE_ANNOTATIONS
// RENDER_ANNOTATIONS

package foo

@Target(AnnotationTarget.TYPE)
annotation class Ann

@Target(AnnotationTarget.TYPE)
annotation class Ann2

@Target(AnnotationTarget.TYPE)
annotation class Ann3

@Target(AnnotationTarget.TYPE)
annotation class Ann4

class Bar<T>

class Outer {
    class NestedStatic<T>
}

class Kotlin {

    fun foo(s: @Ann Outer.NestedStatic<@Ann2 String>) {
    }

    fun foo(): @Ann Outer.NestedStatic<@Ann2 String>? {
        return null
    }

    fun fooArray(s: @Ann Array<@Ann2 Outer.NestedStatic<@Ann3 String>>) {
    }

    fun fooArray(): @Ann Array<@Ann2 Outer.NestedStatic<@Ann3 String>>? {
        return null
    }

    // only Ann survives, as the element types of contravariant arrays are erased to Object
    fun fooArrayIn(s: @Ann Array<in @Ann2 Outer.NestedStatic<@Ann3 String>>) {
    }

    fun fooArrayOut(): @Ann Array<out @Ann2 Outer.NestedStatic<@Ann3 String>>? {
        return null
    }


    fun <T> fooGenericIn(s: @Ann Bar<in @Ann2 Outer.NestedStatic<@Ann3 T>>) {
    }

    fun <T> fooGenericOut(s: @Ann Bar<out @Ann2 Outer.NestedStatic<@Ann3 T>>) {
    }


}
