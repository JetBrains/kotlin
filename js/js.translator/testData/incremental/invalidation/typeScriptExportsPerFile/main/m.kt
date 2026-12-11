@JsExport
fun useClasses(lib1: Lib1Class, lib2: MyClass): Lib1Class = lib2.useLib1(lib1)

fun box(stepId: Int, isWasm: Boolean): String {
    val x = MyClass(stepId).qux()
    if (x != stepId) {
        return "Fail: $x != $stepId"
    }
    return "OK"
}
