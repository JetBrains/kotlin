@JsExport
class MyClass(val stepId: Int) {
    fun useLib1(value: Lib1Class): Lib1Class = value
    @JsName("baz")
    fun qux() = foo() + stepId
}

