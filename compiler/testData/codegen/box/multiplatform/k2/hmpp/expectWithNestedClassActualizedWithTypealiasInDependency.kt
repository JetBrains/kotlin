// IGNORE_HMPP: ANY
// LANGUAGE: +MultiPlatformProjects
// ISSUE: KT-90251

// MODULE: lib-common
// Case 1: companion object in the actual typealias target (the original KT-90251 scenario)
expect class Case1_A() {
    companion object {
        val greeting: String
        fun create(a: Any): String
    }
}

// Case 2: a plain nested class
expect class Case2_A() {
    class Nested() {
        fun foo(a: Any): String
    }

    fun makeNested(): Nested
}

// Case 3: a chain of nested classes
expect class Case3_A() {
    class L1 {
        class L2 {
            class L3() {
                fun deep(a: Any): String
            }
        }
    }

    fun makeL3(): L1.L2.L3
}

// Case 4: a nested class with its own companion object
expect class Case4_A() {
    class Holder {
        companion object {
            fun create(a: Any): String
        }
    }

    fun makeHolder(): Holder

    fun createViaHolder(a: Any): String
}

// Case 5: a nested object
expect class Case5_A() {
    object Registry {
        val name: String
    }

    fun makeRegistry(): Registry

    fun registryName(): String
}

// Case 6: a nested interface
expect class Case6_A() {
    interface Greeter {
        fun greet(): String
    }

    fun makeGreeter(): Greeter
}

// Case 7: a named companion inside a nested class (classId depth 3)
expect class Case7_A() {
    class L1 {
        companion object Named {
            fun create(a: Any): String
        }
    }

    fun createViaNamed(a: Any): String

    fun createViaL1(a: Any): String
}

// Case 8: regression guard - a regular actual class instead of a typealias
expect class Case8_A() {
    class Nested() {
        fun foo(a: Any): String
    }
}

// Case 9: a class nested inside the companion object
expect class Case9_A() {
    companion object {
        class Inside() {
            fun ping(a: Any): String
        }

        fun pingViaInside(a: Any): String
    }
}

// MODULE: lib-platform()()(lib-common)
class Case1_B {
    companion object {
        val greeting: String = "OK"
        fun create(a: Any): String = "OK"
    }
}

actual typealias Case1_A = Case1_B

class Case2_B {
    class Nested {
        fun foo(a: Any): String = "OK"
    }

    fun makeNested(): Nested = Nested()
}

actual typealias Case2_A = Case2_B

class Case3_B {
    class L1 {
        class L2 {
            class L3 {
                fun deep(a: Any): String = "OK"
            }
        }
    }

    fun makeL3(): L1.L2.L3 = L1.L2.L3()
}

actual typealias Case3_A = Case3_B

class Case4_B {
    class Holder {
        companion object {
            fun create(a: Any): String = "OK"
        }
    }

    fun makeHolder(): Holder = Holder()

    fun createViaHolder(a: Any): String = Holder.create(a)
}

actual typealias Case4_A = Case4_B

class Case5_B {
    object Registry {
        val name: String = "OK"
    }

    fun makeRegistry(): Registry = Registry

    fun registryName(): String = Registry.name
}

actual typealias Case5_A = Case5_B

class Case6_B {
    interface Greeter {
        fun greet(): String
    }

    fun makeGreeter(): Greeter = Impl

    private object Impl : Greeter {
        override fun greet(): String = "OK"
    }
}

actual typealias Case6_A = Case6_B

class Case7_B {
    class L1 {
        companion object Named {
            fun create(a: Any): String = "OK"
        }
    }

    fun createViaNamed(a: Any): String = L1.Named.create(a)

    fun createViaL1(a: Any): String = L1.create(a)
}

actual typealias Case7_A = Case7_B

actual class Case8_A {
    actual class Nested {
        actual fun foo(a: Any): String = "OK"
    }
}

class Case9_B {
    companion object {
        class Inside {
            fun ping(a: Any): String = "OK"
        }

        fun pingViaInside(a: Any): String = Inside().ping(a)
    }
}

actual typealias Case9_A = Case9_B

// MODULE: app-common(lib-common)
internal fun checkAll(vararg results: String): String =
    if (results.all { it == "OK" }) "OK" else results.joinToString()

fun commonCase1(): String = checkAll(Case1_A.greeting, Case1_A.create(42))

fun commonCase2(): String = checkAll(Case2_A().makeNested().foo(42))

fun commonCase3(): String = checkAll(Case3_A().makeL3().deep(42))

fun commonCase4(): String {
    val holder = Case4_A().makeHolder()
    return checkAll(Case4_A().createViaHolder(holder))
}

fun commonCase5(): String {
    val registry = Case5_A().makeRegistry()
    return checkAll(registry.name, Case5_A().registryName())
}

fun commonCase6(): String = checkAll(Case6_A().makeGreeter().greet())

fun commonCase7(): String =
    checkAll(Case7_A().createViaNamed(42), Case7_A().createViaL1(42))

fun commonCase8(): String = checkAll(Case8_A.Nested().foo(42))

fun commonCase9(): String = checkAll(Case9_A.pingViaInside(42))

// MODULE: app-platform(lib-platform)()(app-common)
// NOTE: qualified references to nested classifiers via the common names
// (CaseN_A.X) do not resolve yet when the actual is a typealias: expression
// references are reported as unresolved, and type positions silently produce
// unusable types. Nested-class instances therefore flow through members of the
// actualized classes (makeNested/makeL3/... declared in lib-common and
// implemented in lib-platform), and the platform call-sites below use the
// actual names (CaseN_B.X) directly. Companion members via the common names
// (Case1_A.create, Case9_A.pingViaInside) and nested classes of regular
// (non-typealias) actuals (Case8_A.Nested) do resolve.
fun platformCase1(): String = checkAll(Case1_A.greeting, Case1_A.create("platform"))

fun platformCase2(): String = checkAll(Case2_B.Nested().foo("platform"))

fun platformCase3(): String = checkAll(Case3_B.L1.L2.L3().deep("platform"))

fun platformCase4(): String = checkAll(Case4_B.Holder.create("platform"))

fun platformCase5(): String = checkAll(Case5_B.Registry.name)

class Case6_PlatformImpl : Case6_B.Greeter {
    override fun greet(): String = "OK"
}

fun platformCase6(): String = checkAll(commonCase6(), Case6_PlatformImpl().greet())

fun platformCase7(): String =
    checkAll(Case7_B.L1.Named.create("platform"), Case7_B.L1.create("platform"))

fun platformCase8(): String = checkAll(Case8_A.Nested().foo("platform"))

fun platformCase9(): String = checkAll(Case9_B.Companion.Inside().ping("platform"))

fun box(): String {
    val failed = mutableListOf<String>()

    fun verify(name: String, result: String) {
        if (result != "OK") failed += "$name: $result"
    }

    verify("commonCase1", commonCase1())
    verify("commonCase2", commonCase2())
    verify("commonCase3", commonCase3())
    verify("commonCase4", commonCase4())
    verify("commonCase5", commonCase5())
    verify("commonCase6", commonCase6())
    verify("commonCase7", commonCase7())
    verify("commonCase8", commonCase8())
    verify("commonCase9", commonCase9())
    verify("platformCase1", platformCase1())
    verify("platformCase2", platformCase2())
    verify("platformCase3", platformCase3())
    verify("platformCase4", platformCase4())
    verify("platformCase5", platformCase5())
    verify("platformCase6", platformCase6())
    verify("platformCase7", platformCase7())
    verify("platformCase8", platformCase8())
    verify("platformCase9", platformCase9())

    return if (failed.isEmpty()) "OK" else "FAIL: " + failed.joinToString()
}
