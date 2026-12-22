// MODULE: library1
// MODULE_KIND: LibraryBinary
// FILE: Outer.kt
package library1

class Outer {
    class Nested {
        typealias StringAlias = String
    }
}

// MODULE: expansion(library1)
// FILE: expansion.kt
package expansion

import library1.*

val propertyWithExpandedType: Outer.Nested.StringAlias = ""

// MODULE: main(expansion, library1)
// MODULE_KIND: Source
// FILE: main.kt

// callable: expansion/propertyWithExpandedType
