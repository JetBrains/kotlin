// ISSUE: KT-91523
// MODULE: lib
// FILE: Parent.java

import lombok.experimental.SuperBuilder;

@SuperBuilder
public class Parent {
    public String a;
}

// FILE: lombok.config
lombok.builder.className=Special*Builder

// MODULE: main(lib)

// FILE: Child.java

import lombok.experimental.SuperBuilder;

// 'buildMethodName' must match Parent or Java will fail to compile.
@SuperBuilder
public class Child extends Parent {
    public int b;
}

// FILE: test.kt

import kotlin.test.assertEquals

fun box(): String {
    val pbuilder: Parent.SpecialParentBuilder<*, *> = Parent.builder()
    val parent = pbuilder.a("1").build()
    assertEquals("1", parent.a)
    val cbuilder: Child.SpecialChildBuilder<*, *> = Child.builder()
    val child = cbuilder.b(1).a("1").build()
    assertEquals("1", child.a)
    assertEquals(1, child.b)
    return "OK"
}

// FILE: lombok.config
lombok.builder.className=Special*Builder
