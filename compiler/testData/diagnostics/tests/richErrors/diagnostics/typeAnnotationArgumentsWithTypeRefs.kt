// RUN_PIPELINE_TILL: CODEGEN
// FIR_DUMP
error class E1

@Target(AnnotationTarget.TYPE)
annotation class Ann(val values: Array<String>)

interface I

// Type annotations of a supertype and of a union expansion with type refs in their arguments
class C : @Ann(arrayOf<String>()) I

// `TB` is declared later, so the union is resolved again during the SUPER_TYPES phase
typealias U = @Ann(arrayOf<String>()) TB | E1
typealias TB = String

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, collectionLiteral, interfaceDeclaration,
primaryConstructor, propertyDeclaration, typeAliasDeclaration */
