// CORRECT_ERROR_TYPES
// FILE: other.kt

package other

class Names

// FILE: Names.kt

package test.generation

class Names

// FILE: test.kt

package test.generation

import other.Names

class WithExplicitImport {
    class test

    val imported: Names? = null

    val samePackage: test.generation.Names? = null
}
