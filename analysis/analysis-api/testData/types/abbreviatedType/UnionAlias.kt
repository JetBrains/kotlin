// LANGUAGE: +RichErrors
// MODULE: expansion
// FILE: expansion.kt
package expansion

error class NotFound

typealias UnionAlias = String | NotFound

val propertyWithExpandedType: UnionAlias = ""

// MODULE: main(expansion)
// MODULE_KIND: Source
// FILE: main.kt

// callable: expansion/propertyWithExpandedType
