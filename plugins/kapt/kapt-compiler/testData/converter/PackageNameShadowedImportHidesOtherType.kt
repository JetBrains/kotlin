// CORRECT_ERROR_TYPES
// FILE: lib.kt

package test.lib

class Names

// FILE: Names.kt

package test.generation

class Names

// FILE: test.kt

package test.generation

class WithHiddenTypes {
    class test

    val samePackage: Names? = null

    // An import of test.lib.Names would hide test.generation.Names
    val otherPackage: test.lib.Names? = null
}
