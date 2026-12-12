// ISSUE: KT-86149

// FILE: Parent.java

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

@SuperBuilder
@NoArgsConstructor
@Getter
@Setter
public class Parent {
    private String a;
}

// FILE: Child.kt

import lombok.experimental.SuperBuilder

// TODO: the semantics of a Kotlin `@SuperBuilder` class extending a Java one is design-dependent. Lombok's own
//  child calls the `protected Parent(ParentBuilder<?, ?> b)` constructor, which a Kotlin primary constructor
//  can't; here the child delegates to the no-arg constructor, and the parent's builder fields are expected to be
//  applied to the instance afterwards.
@SuperBuilder
class Child(val b: Int) : Parent()

// FILE: main.kt

import kotlin.test.assertEquals

fun box(): String {
    val child = Child.builder().a("a").b(1).build()
    assertEquals("a", child.a)
    assertEquals(1, child.b)

    val child2: Child = Child.builder().b(2).a("x").build()
    assertEquals("x", child2.a)
    assertEquals(2, child2.b)

    val parent = Parent.builder().a("p").build()
    assertEquals("p", parent.a)

    return "OK"
}
