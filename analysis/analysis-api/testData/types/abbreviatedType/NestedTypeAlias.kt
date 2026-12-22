// MODULE: expansion
// FILE: expansion.kt
package expansion

class Outer {
    class Nested {
        typealias StringAlias = String
    }
}

val propertyWithExpandedType: Outer.Nested.StringAlias = ""

// MODULE: main(expansion)
// MODULE_KIND: Source
// FILE: main.kt

// callable: expansion/propertyWithExpandedType
