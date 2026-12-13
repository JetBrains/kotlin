package test.generation

open class BaseWithTest {
    class test
}

interface InterfaceWithTest {
    class test
}

open class BaseWithPrivateTest {
    private class test
}

class InheritingFromClass : BaseWithTest() {
    val samePackageType: Names? = null
    val inheritedNestedType: BaseWithTest.test? = null
}

class InheritingFromInterface : InterfaceWithTest {
    val samePackageType: Names? = null
    val inheritedNestedType: InterfaceWithTest.test? = null
}

// A private nested class is not inherited, so it does not shadow the package name
class InheritingPrivateNestedClass : BaseWithPrivateTest() {
    val samePackageType: Names? = null
}

class Names
