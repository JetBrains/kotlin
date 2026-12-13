package test.generation

@Target(AnnotationTarget.CLASS)
annotation class Marker

@Marker
object Names {
    object test {
        object TestClass
    }
}
