// ISSUE: KT-91523
// MODULE: lib
// FILE: Parent.java

import lombok.experimental.SuperBuilder;

@SuperBuilder(builderMethodName = "creator", buildMethodName = "create")
public class Parent {
    public String a;
}

// MODULE: main(lib)
// FILE: Child.java

import lombok.experimental.SuperBuilder;

// 'buildMethodName' must match Parent or Java will fail to compile.
@SuperBuilder(buildMethodName = "create")
public class Child extends Parent {
    public int b;
}

// FILE: test.kt

import kotlin.test.assertEquals

fun box(): String {
    val parent = Parent.creator().a("1").create()
    assertEquals("1", parent.a)
    val child = Child.builder().b(1).a("1").create()
    assertEquals("1", child.a)
    assertEquals(1, child.b)
    return "OK"
}
