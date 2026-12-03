// WITH_FIR_TEST_COMPILER_PLUGIN
package foo

interface MyInterface

@org.jetbrains.kotlin.plugin.sandbox.WithCompanion(MyInterface::class)
class MyClass

// class: foo/MyClass.Companion
