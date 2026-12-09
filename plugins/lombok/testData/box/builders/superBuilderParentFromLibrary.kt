// ISSUE: KT-91523
// MODULE: lib
// FILE: Parent.java

import lombok.experimental.SuperBuilder;

@SuperBuilder
public class Parent {
    public String a;
}

// MODULE: main(lib)
// FILE: Child.java

import lombok.experimental.SuperBuilder;

@SuperBuilder
public class Child extends Parent {
    public int b;
}

// FILE: test.kt

import kotlin.test.assertEquals

fun box(): String {
    val parent = Parent.builder().a("1").build()
    assertEquals("1", parent.a)
    val child = Child.builder().b(1).a("1").build()
    assertEquals("1", child.a)
    assertEquals(1, child.b)
    return "OK"
}
