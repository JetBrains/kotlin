// ISSUE: KT-86149

// FILE: Parent.kt

import lombok.experimental.SuperBuilder

// TODO: the semantics of a Java `@SuperBuilder` class extending a Kotlin one is design-dependent. Lombok
//  generates `protected Child(ChildBuilder<?, ?> b) { super(b); ... }` in the Java child, so the Kotlin parent
//  has to provide a constructor taking its own builder (`protected constructor(b: ParentBuilder<*, *>)`).
@SuperBuilder
open class Parent(val a: String)

// FILE: Child.java

import lombok.Getter;
import lombok.experimental.SuperBuilder;

@SuperBuilder
@Getter
public class Child extends Parent {
    private int b;
}

// FILE: main.kt

import kotlin.test.assertEquals

fun box(): String {
    val child = Child.builder().a("a").b(1).build()
    assertEquals("a", child.a)
    assertEquals(1, child.b)

    val child2: Child = Child.builder().b(2).a("x").build()
    assertEquals("x", child2.a)
    assertEquals(2, child2.b)

    assertEquals("p", Parent.builder().a("p").build().a)

    return "OK"
}
