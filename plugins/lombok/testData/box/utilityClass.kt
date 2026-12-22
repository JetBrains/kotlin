// ISSUE: KT-91123
// FULL_JDK
// DUMP_IR
// FILE: Outer.java

import lombok.experimental.UtilityClass;

public class Outer {
    @UtilityClass
    public class Inner {
        public int defaultField = 3;
    }
}

// FILE: UtilityClassExample.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class UtilityClassExample {
    public int defaultField = 42;

    public int twice(int value) {
        return value * 2;
    }

    public class Nested {
        public int value() {
            return 7;
        }
    }
}

// FILE: test.kt

import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Modifier
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

fun box(): String {
    assertTrue(Modifier.isFinal(Outer.Inner::class.java.modifiers))
    assertTrue(Modifier.isStatic(Outer.Inner::class.java.modifiers))
    assertEquals(3, Outer.Inner.defaultField)

    assertEquals(42, UtilityClassExample.defaultField)
    assertEquals(84, UtilityClassExample.twice(42))

    assertTrue(Modifier.isFinal(UtilityClassExample::class.java.modifiers))
    assertTrue(Modifier.isStatic(UtilityClassExample.Nested::class.java.modifiers))
    assertEquals(7, UtilityClassExample.Nested().value())

    val constructor = UtilityClassExample::class.java.declaredConstructors.single()
    assertTrue(Modifier.isPrivate(constructor.modifiers))
    constructor.isAccessible = true
    val exception = assertFailsWith<InvocationTargetException> {
        constructor.newInstance()
    }
    assertTrue(exception.targetException is UnsupportedOperationException)
    assertEquals(
        "This is a utility class and cannot be instantiated",
        exception.targetException.message,
    )

    return "OK"
}
