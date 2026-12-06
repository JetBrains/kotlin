// LANGUAGE: +RichErrors
// MODULE: expansion
// FILE: expansion.kt
package expansion

error class NotFound

typealias ParameterizedUnionAlias<T> = List<T> | NotFound

val propertyWithExpandedType: ParameterizedUnionAlias<String> = TODO()

// MODULE: main(expansion)
// MODULE_KIND: Source
// FILE: main.kt

// callable: expansion/propertyWithExpandedType
