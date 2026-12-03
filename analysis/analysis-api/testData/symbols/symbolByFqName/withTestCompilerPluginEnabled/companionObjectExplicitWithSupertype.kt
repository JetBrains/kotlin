// WITH_FIR_TEST_COMPILER_PLUGIN
package foo

interface MyInterface

@org.jetbrains.kotlin.plugin.sandbox.WithCompanion(MyInterface::class)
class MyClass {
    companion object
}

// class: foo/MyClass.Companion
