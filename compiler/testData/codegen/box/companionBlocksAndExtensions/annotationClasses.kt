// LANGUAGE: +CompanionBlocks
// WITH_STDLIB

// FILE: declarations.kt
annotation class Members(val x: Int) {
    companion {
        const val CONST = 42
        const val CONST_STRING = "const"
        const val CONST_EXPRESSION = CONST + 1
        const val CONST_FROM_NESTED = Outer.Inner.V * 2
        const val CONST_TEMPLATE = "$CONST_STRING:$CONST"
    }
}

annotation class WithDefaults(
    val a: Int = DEFAULT_A,
    val b: String = WithDefaults.DEFAULT_B,
) {
    companion {
        const val DEFAULT_A = 1
        const val DEFAULT_B = "b"
    }
}

annotation class Outer(val inner: Inner = Inner()) {
    annotation class Inner(val v: Int = V) {
        companion {
            const val V = 7
        }
    }
}

annotation class Marker(val value: String = Members.CONST_STRING)

annotation class AnnotatedConsts {
    companion {
        @Marker
        const val ANNOTATED = 1

        @Marker(WithDefaults.DEFAULT_B)
        @Members(ANNOTATED)
        const val ANNOTATED_WITH_SIBLING = 2
    }
}

annotation class SelfAnnotated(val value: Int = ID) {
    companion {
        @SelfAnnotated(ID + 1)
        const val ID = 1
    }
}

var initLog = ""

annotation class ConstInBoth {
    companion {
        const val BLOCK = "block"
    }

    companion object {
        const val OBJECT = BLOCK + "+object"
        val nonConst: String = run { initLog += "O"; "nonConst" }
    }
}

// FILE: box.kt
@Members(Members.CONST)
fun annotatedWithConst() {}

@Members(Members.CONST_EXPRESSION + Outer.Inner.V)
fun annotatedWithConstExpression() {}

@WithDefaults
@Outer
@SelfAnnotated
fun annotatedWithDefaults() {}

fun <T> assertEq(expected: T, actual: T, message: String) {
    if (expected != actual) throw AssertionError("$message: expected <$expected>, actual <$actual>")
}

inline fun inlineCall(f: () -> Int): Int = f()

fun testConsts() {
    assertEq(42, Members.CONST, "CONST")
    assertEq("const", Members.CONST_STRING, "CONST_STRING")
    assertEq(43, Members.CONST_EXPRESSION, "CONST_EXPRESSION")
    assertEq(14, Members.CONST_FROM_NESTED, "CONST_FROM_NESTED")
    assertEq("const:42", Members.CONST_TEMPLATE, "CONST_TEMPLATE")
    assertEq("const42", Members.CONST_STRING + Members.CONST, "concatenation")
    assertEq(7, Outer.Inner.V, "Outer.Inner.V")
    assertEq(3, AnnotatedConsts.ANNOTATED + AnnotatedConsts.ANNOTATED_WITH_SIBLING, "AnnotatedConsts")
    assertEq(1, SelfAnnotated.ID, "SelfAnnotated.ID")

    val fromWhen = when (42) {
        Members.CONST -> "matched"
        else -> "fail"
    }
    assertEq("matched", fromWhen, "const in when")
}

fun testCallableReferences() {
    assertEq(42, (Members::CONST)(), "::CONST")
    assertEq(42, Members::CONST.get(), "::CONST.get()")
    assertEq(42, inlineCall(Members::CONST), "::CONST inline")
    assertEq("const", listOf(Unit).map { (Members::CONST_STRING)() }.single(), "::CONST_STRING in lambda")
    assertEq(7, (Outer.Inner::V)(), "Outer.Inner::V")
}

fun testDefaultsAndInstances() {
    val defaults = WithDefaults()
    assertEq(WithDefaults.DEFAULT_A, defaults.a, "WithDefaults.a")
    assertEq(WithDefaults.DEFAULT_B, defaults.b, "WithDefaults.b")

    val explicit = WithDefaults(b = WithDefaults.DEFAULT_B + Members.CONST_STRING)
    assertEq("bconst", explicit.b, "WithDefaults explicit b")
    assertEq(WithDefaults(), WithDefaults(WithDefaults.DEFAULT_A, WithDefaults.DEFAULT_B), "WithDefaults equals")

    assertEq(Members.CONST, Members(Members.CONST).x, "Members instance")
    assertEq(Outer.Inner.V, Outer().inner.v, "nested default")
    assertEq(1, Outer(Outer.Inner(1)).inner.v, "nested explicit")
    assertEq("const", Marker().value, "Marker default")
    assertEq(SelfAnnotated.ID, SelfAnnotated().value, "SelfAnnotated default")
}

fun testConstInBoth() {
    assertEq("block", ConstInBoth.BLOCK, "ConstInBoth.BLOCK")
    assertEq("block+object", ConstInBoth.OBJECT, "ConstInBoth.OBJECT")
    assertEq("", initLog, "consts do not initialize the companion object")
    assertEq("nonConst", ConstInBoth.nonConst, "ConstInBoth.nonConst")
    assertEq("O", initLog, "non-const initializes the companion object")
}

fun box(): String {
    testConsts()
    testCallableReferences()
    testDefaultsAndInstances()
    testConstInBoth()
    return "OK"
}
