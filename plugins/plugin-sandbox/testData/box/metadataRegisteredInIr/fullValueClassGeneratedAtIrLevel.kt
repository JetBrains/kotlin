// DUMP_IR
// ISSUE: KT-91360
// LANGUAGE: +FullValueClasses
// WITH_STDLIB

// MODULE: a
// FILE: src.kt
import org.jetbrains.kotlin.plugin.sandbox.GenerateClassFamily

open class SourceBase

@GenerateClassFamily
class Marker

// MODULE: b(a)
// FILE: main.kt
fun box(): String {
    val value = GeneratedFullValue()
    if (value.x != 42) return "FAIL x: ${value.x}"
    if (value.foo() != "ok") return "FAIL foo: ${value.foo()}"

    val valueWithParameter = GeneratedFullValueWithParameter(1)
    if (valueWithParameter.x != 1) return "FAIL x of class with parameter: ${valueWithParameter.x}"
    return "OK"
}
