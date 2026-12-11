@JsExport
class MyClass(val stepId: Int) {
    fun useLib1(value: Lib1Class): Lib1Class = value
    fun qux() = foo() + stepId
}

