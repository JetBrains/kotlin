// MODULE: lib
// WITH_FIR_TEST_COMPILER_PLUGIN
// FILE: lib.kt
package test

interface Base

@org.jetbrains.kotlin.plugin.sandbox.WithCompanion(Base::class)
class Owner

// MODULE: main(lib)
// WITH_FIR_TEST_COMPILER_PLUGIN
// FILE: main.kt
package test

// class: test/Owner
