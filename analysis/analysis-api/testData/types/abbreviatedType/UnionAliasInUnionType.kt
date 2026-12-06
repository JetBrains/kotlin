// LANGUAGE: +RichErrors
// MODULE: expansion
// FILE: expansion.kt
package expansion

error class NotFound
error object AccessDenied

typealias UnionAlias = NotFound | AccessDenied

val propertyWithExpandedType: String | UnionAlias = ""

// MODULE: main(expansion)
// MODULE_KIND: Source
// FILE: main.kt

// callable: expansion/propertyWithExpandedType
