// LANGUAGE: +RichErrors
// MODULE: library1
// MODULE_KIND: LibraryBinary
// FILE: UnionAlias.kt
package library1

error class NotFound

typealias UnionAlias = String | NotFound

// MODULE: expansion(library1)
// FILE: expansion.kt
package expansion

import library1.*

val propertyWithExpandedType: UnionAlias = ""

// MODULE: main(expansion, library1)
// MODULE_KIND: Source
// FILE: main.kt

// callable: expansion/propertyWithExpandedType
