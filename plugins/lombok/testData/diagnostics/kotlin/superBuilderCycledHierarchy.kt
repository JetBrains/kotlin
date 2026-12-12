// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-86149

import lombok.experimental.SuperBuilder

// Cyclic supertypes are an error of their own; the builder generation must not loop or crash on them, and each
// builder gets only the fields of its own class.
@SuperBuilder
open class X1(val field1: String) : <!CYCLIC_INHERITANCE_HIERARCHY!>X2<!>("")

@SuperBuilder
open class X2(val field2: String) : <!CYCLIC_INHERITANCE_HIERARCHY!>X1<!>("")

@SuperBuilder
open class Self(val field: String) : <!CYCLIC_INHERITANCE_HIERARCHY!>Self<!>("")

@SuperBuilder
open class Y1(val field1: String) : <!CYCLIC_INHERITANCE_HIERARCHY!>Y2<!>("")

@SuperBuilder
open class Y2(val field2: String) : <!CYCLIC_INHERITANCE_HIERARCHY!>Y3<!>("")

@SuperBuilder
open class Y3(val field3: String) : <!CYCLIC_INHERITANCE_HIERARCHY!>Y1<!>("")

// A class outside of the cycle extending a class from it.
@SuperBuilder
class Outside(field1: String, val field4: String) : X1(field1)

fun test() {
    X1.builder().field1("1").<!UNRESOLVED_REFERENCE!>field2<!>("2")
    X2.builder().field2("2").<!UNRESOLVED_REFERENCE!>field1<!>("1")
    Self.builder().field("s")
    Y1.builder().field1("1").<!UNRESOLVED_REFERENCE!>field3<!>("3")
    Outside.builder().field4("4")
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, primaryConstructor, propertyDeclaration, stringLiteral */
