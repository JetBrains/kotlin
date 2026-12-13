package test.generation

@Target(AnnotationTarget.CLASS)
annotation class Marker

@Marker
class GenericClass<test> {
    val samePackageType: Names? = null

    inner class Inner {
        val innerSamePackageType: Names? = null
    }
}

class ClassWithoutClassTypeParameters {
    fun <test> method(parameter: Names?): Names? = parameter
}

class Names
