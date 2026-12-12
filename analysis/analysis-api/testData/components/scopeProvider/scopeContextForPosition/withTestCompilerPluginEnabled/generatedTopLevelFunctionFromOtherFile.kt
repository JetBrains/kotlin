// WITH_FIR_TEST_COMPILER_PLUGIN
// FILE: main.kt
package test

fun usage(value: MyClass) {
    <expr>value</expr>
}

// FILE: MyClass.kt
package test

@org.jetbrains.kotlin.plugin.sandbox.DummyFunction
class MyClass
