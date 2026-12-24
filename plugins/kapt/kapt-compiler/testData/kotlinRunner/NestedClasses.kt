// SKIP_CLASSFILE_APT: testStubsAndIncrementalDataForNestedClasses: this mode writes no stubs

package test

internal class Simple {
    @MyAnnotation
    fun myMethod() {}

    class NestedClass {
        class NestedNestedClass
    }

    inner class InnerClass
    companion object
}

internal annotation class MyAnnotation
