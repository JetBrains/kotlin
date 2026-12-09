package test.generation

class GenericClass<test> {
    val samePackageType: Names? = null

    inner class Inner {
        val innerSamePackageType: Names? = null
    }
}

class ClassWithoutClassTypeParameters {
    fun <test> method(parameter: Names?): Names? = parameter
}

class GenericSubclass<test> : BaseClass()

open class BaseClass

class Names
