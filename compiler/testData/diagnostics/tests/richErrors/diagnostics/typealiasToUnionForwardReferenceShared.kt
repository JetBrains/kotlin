// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error class E1

@Target(AnnotationTarget.TYPE)
annotation class Tag<T>

// `NTB` and `TB` are declared after their uses, so the unions are resolved again during the SUPER_TYPES phase.
// The explicit constructor call and the delegate field share the type arguments of the supertype.
open class Base<T>(x: T)
class Child : Base<NTB | E1>(null)

interface Delegated<T>
class Delegating(impl: Delegated<NTB | E1>) : Delegated<NTB | E1> by impl

// The type arguments of an annotation
typealias Tagged = @Tag<<!NON_ERROR_COMPONENT_WRONG_POSITION_IN_UNION_TYPE, NON_ERROR_COMPONENT_WRONG_POSITION_IN_UNION_TYPE!>E1 | TB<!>> TB | E1

typealias NTB = String?
typealias TB = String

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, inheritanceDelegation, interfaceDeclaration,
nullableType, primaryConstructor, typeAliasDeclaration, typeParameter */
