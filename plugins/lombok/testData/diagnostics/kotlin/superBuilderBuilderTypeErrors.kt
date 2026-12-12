// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-86149

import lombok.experimental.SuperBuilder

@SuperBuilder
open class Parent(val a: String)

@SuperBuilder
class Child(a: String, val b: Int) : Parent(a)

@SuperBuilder
class Sibling(a: String, val c: Long) : Parent(a)

fun test() {
    // The parent builder knows nothing of the child's fields, nor a child builder of its sibling's.
    Parent.builder().a("a").<!UNRESOLVED_REFERENCE!>b<!>(1)
    Child.builder().a("a").<!UNRESOLVED_REFERENCE!>c<!>(1L)

    // Setters are typed after their properties.
    Child.builder().a(<!ARGUMENT_TYPE_MISMATCH!>1<!>)
    Child.builder().b(<!ARGUMENT_TYPE_MISMATCH!>"1"<!>)
    Child.builder().a(<!NULL_FOR_NONNULL_TYPE!>null<!>)

    // `build()` returns the class of the builder, not a subclass.
    val child: Child = Parent.builder().a("a").<!INITIALIZER_TYPE_MISMATCH!>build<!>()
    val sibling: Sibling = Child.builder().a("a").b(1).<!INITIALIZER_TYPE_MISMATCH!>build<!>()

    // A parent builder can't be assigned where a child builder is expected.
    val childBuilder: Child.ChildBuilder<*, *> = Parent.<!INITIALIZER_TYPE_MISMATCH!>builder<!>()

    // The type parameters are bounded: `C : Parent`, `B : ParentBuilder<C, B>`.
    val wrongBuilder: Parent.ParentBuilder<<!UPPER_BOUND_VIOLATED!>String<!>, *>? = null

    // The implementation of the builder is private, as in Lombok.
    Parent.<!CANNOT_INFER_PARAMETER_TYPE, CANNOT_INFER_PARAMETER_TYPE, INVISIBLE_REFERENCE!>ParentBuilderImpl<!>()
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, integerLiteral, localProperty, nullableType,
primaryConstructor, propertyDeclaration, starProjection, stringLiteral */
