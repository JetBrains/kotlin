package test.generation

@Target(AnnotationTarget.CLASS)
annotation class Marker

open class BaseWithTest {
    class test
}

interface InterfaceWithTest {
    class test
}

@Marker
class InheritingFromClass : BaseWithTest() {
    val samePackageType: Names? = null
    val inheritedNestedType: BaseWithTest.test? = null
}

@Marker
class InheritingFromInterface : InterfaceWithTest {
    val samePackageType: Names? = null
    val inheritedNestedType: InterfaceWithTest.test? = null
}

class Names
