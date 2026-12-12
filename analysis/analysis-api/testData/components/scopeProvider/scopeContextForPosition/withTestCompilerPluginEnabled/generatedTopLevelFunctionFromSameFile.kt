// WITH_FIR_TEST_COMPILER_PLUGIN
package test

@org.jetbrains.kotlin.plugin.sandbox.DummyFunction
class MyClass

fun usage(value: MyClass) {
    <expr>value</expr>
}
