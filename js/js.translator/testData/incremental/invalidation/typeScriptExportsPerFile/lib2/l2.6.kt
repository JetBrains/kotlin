@JsExport
class MyClass(val stepId: Int) {
    fun useLib1(value: Lib1Class): Lib1Class = value
    @JsName("bar")
    fun qux() = foo() + stepId
}

