// LANGUAGE: +MultiPlatformProjects
// WITH_STDLIB
// ISSUE: KT-90251, KT-92821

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

// Case 10: the nested class in type positions of its own members
expect class Case10_A() {
    class Nested() {
        fun text(): String

        fun self(): Nested

        fun takeSelf(other: Nested): String

        val clone: Nested
    }

    fun makeNested(): Nested
}

// Case 11: the nested class in its own supertype, including as a type argument
expect class Case11_A() {
    class Nested() : Comparable<Nested> {
        fun text(): String

        override fun compareTo(other: Nested): Int
    }

    fun makeNested(): Nested
}

// Case 12: the nested class in an extension receiver type position
expect class Case12_A() {
    class Item() {
        fun name(): String
    }

    fun Item.decorated(): String

    fun makeItem(): Item
}

// Case 13: the nested class in type argument positions inside the nested class
expect class Case13_A() {
    class Nested() {
        fun text(): String

        fun selfList(): List<Nested>

        fun takeList(items: List<Nested>): String

        fun applySelf(op: (Nested) -> String): String

        val protoList: List<Nested>
    }

    fun makeNested(): Nested
}

// Case 14: the nested class in type positions of the outer class members
expect class Case14_A() {
    class Item() {
        fun name(): String
    }

    fun makeItem(): Item

    fun makeItemOrNull(flag: Boolean): Item?

    fun makeList(): List<Item>

    fun takeList(items: List<Item>): String

    fun applyToItem(op: (Item) -> String): String

    val protoList: List<Item>
}

// Case 15: multiple nested classes referenced in each other's type positions
expect class Case15_A() {
    class First() {
        fun text(): String

        fun toSecond(): Second

        fun secondsList(): List<Second>
    }

    class Second() {
        fun text(): String

        fun toFirst(): First

        fun firstsList(): List<First>
    }

    fun makeFirst(): First

    fun makeSecond(): Second

    fun both(first: First, second: Second): String

    fun firstsToSeconds(firsts: List<First>): List<Second>
}

// Case 16: a chain of nested classes in type positions at every level
expect class Case16_A() {
    class L1 {
        class L2 {
            class L3() {
                fun text(): String

                fun self(): L3
            }

            fun makeL3(): L3

            fun takeL3(l3: L3): String

            fun l3List(): List<L3>
        }

        fun makeL2(): L2

        fun makeL3Deep(): L2.L3
    }

    fun makeL1(): L1

    fun makeL3(): L1.L2.L3

    fun consumeL3(l3: L1.L2.L3): String

    fun makeL3List(): List<L1.L2.L3>

    val prototypeL3: L1.L2.L3
}

// Case 17: the nested class in type parameter bound positions
expect class Case17_A() {
    class Item() {
        fun name(): String
    }

    class Holder<T : Item>() {
        fun describe(item: T): String
    }

    fun makeItem(): Item

    fun <T : Item> takeBounded(item: T): String

    fun makeHolder(): Holder<Item>
}

// Case 18: nullable nested class type in a member signature inside the nested class.
expect class Case18_A() {
    class Nested() {
        fun text(): String

        fun selfOrNull(flag: Boolean): Nested?
    }

    fun makeNested(): Nested
}

// Case 19: a sibling nested interface in the supertype position of a nested class.
expect class Case19_A() {
    interface Named {
        fun name(): String
    }

    class Impl() : Named {
        override fun name(): String

        fun extra(): String
    }

    fun makeImpl(): Impl

    fun describeNamed(n: Named): String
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

class Case10_B {
    class Nested {
        fun text(): String = "OK"

        fun self(): Nested = Nested()

        fun takeSelf(other: Nested): String = "OK"

        val clone: Nested get() = Nested()
    }

    fun makeNested(): Nested = Nested()
}

actual typealias Case10_A = Case10_B

class Case11_B {
    class Nested : Comparable<Nested> {
        fun text(): String = "OK"

        override fun compareTo(other: Nested): Int = 0
    }

    fun makeNested(): Nested = Nested()
}

actual typealias Case11_A = Case11_B

class Case12_B {
    class Item {
        fun name(): String = "OK"
    }

    fun Item.decorated(): String = "OK"

    fun makeItem(): Item = Item()
}

actual typealias Case12_A = Case12_B

class Case13_B {
    class Nested {
        fun text(): String = "OK"

        fun selfList(): List<Nested> = listOf(Nested())

        fun takeList(items: List<Nested>): String = "OK"

        fun applySelf(op: (Nested) -> String): String = op(Nested())

        val protoList: List<Nested> get() = listOf(Nested())
    }

    fun makeNested(): Nested = Nested()
}

actual typealias Case13_A = Case13_B

class Case14_B {
    class Item {
        fun name(): String = "OK"
    }

    fun makeItem(): Item = Item()

    fun makeItemOrNull(flag: Boolean): Item? = if (flag) Item() else null

    fun makeList(): List<Item> = listOf(Item())

    fun takeList(items: List<Item>): String = "OK"

    fun applyToItem(op: (Item) -> String): String = op(Item())

    val protoList: List<Item> = listOf(Item())
}

actual typealias Case14_A = Case14_B

class Case15_B {
    class First {
        fun text(): String = "OK"

        fun toSecond(): Second = Second()

        fun secondsList(): List<Second> = listOf(Second())
    }

    class Second {
        fun text(): String = "OK"

        fun toFirst(): First = First()

        fun firstsList(): List<First> = listOf(First())
    }

    fun makeFirst(): First = First()

    fun makeSecond(): Second = Second()

    fun both(first: First, second: Second): String = "OK"

    fun firstsToSeconds(firsts: List<First>): List<Second> = firsts.map { Second() }
}

actual typealias Case15_A = Case15_B

class Case16_B {
    class L1 {
        class L2 {
            class L3 {
                fun text(): String = "OK"

                fun self(): L3 = L3()
            }

            fun makeL3(): L3 = L3()

            fun takeL3(l3: L3): String = "OK"

            fun l3List(): List<L3> = listOf(L3())
        }

        fun makeL2(): L2 = L2()

        fun makeL3Deep(): L2.L3 = L2.L3()
    }

    fun makeL1(): L1 = L1()

    fun makeL3(): L1.L2.L3 = L1.L2.L3()

    fun consumeL3(l3: L1.L2.L3): String = "OK"

    fun makeL3List(): List<L1.L2.L3> = listOf(L1.L2.L3())

    val prototypeL3: L1.L2.L3 = L1.L2.L3()
}

actual typealias Case16_A = Case16_B

class Case17_B {
    class Item {
        fun name(): String = "OK"
    }

    class Holder<T : Item> {
        fun describe(item: T): String = "OK"
    }

    fun makeItem(): Item = Item()

    fun <T : Item> takeBounded(item: T): String = "OK"

    fun makeHolder(): Holder<Item> = Holder()
}

actual typealias Case17_A = Case17_B

class Case18_B {
    class Nested {
        fun text(): String = "OK"

        fun selfOrNull(flag: Boolean): Nested? = if (flag) Nested() else null
    }

    fun makeNested(): Nested = Nested()
}

actual typealias Case18_A = Case18_B

class Case19_B {
    interface Named {
        fun name(): String
    }

    class Impl : Named {
        override fun name(): String = "OK"

        fun extra(): String = "OK"
    }

    fun makeImpl(): Impl = Impl()

    fun describeNamed(n: Named): String = "OK"
}

actual typealias Case19_A = Case19_B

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

fun commonCase10(): String {
    val nested = Case10_A().makeNested()
    return checkAll(
        nested.text(),
        nested.takeSelf(nested),
        nested.self().text(),
        nested.clone.text(),
    )
}

fun commonCase11(): String {
    val nested = Case11_A().makeNested()
    return checkAll(
        nested.text(),
        if (nested.compareTo(nested) == 0) "OK" else "FAIL: ${nested.compareTo(nested)}",
    )
}

fun commonCase12(): String {
    val a = Case12_A()
    val item = a.makeItem()
    return checkAll(with(a) { item.decorated() })
}

fun commonCase13(): String {
    val nested = Case13_A().makeNested()
    val names = nested.selfList().joinToString { it.text() }
    return checkAll(
        nested.text(),
        if (names == "OK") "OK" else "FAIL: $names",
        nested.takeList(nested.protoList),
        nested.applySelf { it.text() },
    )
}

fun commonCase14(): String {
    val a = Case14_A()
    val names = a.makeList().joinToString { it.name() }
    return checkAll(
        a.makeItem().name(),
        if (names == "OK") "OK" else "FAIL: $names",
        a.takeList(a.protoList),
        a.applyToItem { it.name() },
        a.makeItemOrNull(true)?.name() ?: "FAIL: null",
        if (a.makeItemOrNull(false) == null) "OK" else "FAIL: non-null",
    )
}

fun commonCase15(): String {
    val a = Case15_A()
    val first = a.makeFirst()
    val second = a.makeSecond()
    val secondsNames = first.secondsList().joinToString { it.text() }
    val firstsNames = second.firstsList().joinToString { it.text() }
    val converted = a.firstsToSeconds(listOf(first)).joinToString { it.text() }
    return checkAll(
        first.text(),
        second.text(),
        first.toSecond().text(),
        second.toFirst().text(),
        if (secondsNames == "OK") "OK" else "FAIL: $secondsNames",
        if (firstsNames == "OK") "OK" else "FAIL: $firstsNames",
        a.both(first, second),
        if (converted == "OK") "OK" else "FAIL: $converted",
    )
}

fun commonCase16(): String {
    val a = Case16_A()
    val l3 = a.makeL3()
    val names = a.makeL3List().joinToString { it.text() }
    val deepNames = a.makeL1().makeL2().l3List().joinToString { it.text() }
    return checkAll(
        l3.text(),
        l3.self().text(),
        a.consumeL3(l3),
        a.prototypeL3.text(),
        a.makeL1().makeL2().makeL3().text(),
        a.makeL1().makeL3Deep().text(),
        a.makeL1().makeL2().takeL3(l3),
        if (names == "OK") "OK" else "FAIL: $names",
        if (deepNames == "OK") "OK" else "FAIL: $deepNames",
    )
}

fun commonCase17(): String {
    val a = Case17_A()
    val item = a.makeItem()
    return checkAll(
        a.takeBounded(item),
        a.makeHolder().describe(item),
    )
}

fun commonCase18(): String {
    val nested = Case18_A().makeNested()
    return checkAll(
        nested.text(),
        nested.selfOrNull(true)?.text() ?: "FAIL: null",
        if (nested.selfOrNull(false) == null) "OK" else "FAIL: non-null",
    )
}

fun commonCase19(): String {
    val a = Case19_A()
    val impl = a.makeImpl()
    return checkAll(
        impl.name(),
        impl.extra(),
        a.describeNamed(impl),
    )
}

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

fun platformCase10(): String =
    checkAll(Case10_B.Nested().self().text(), Case10_B.Nested().takeSelf(Case10_B.Nested()))

fun platformCase11(): String {
    val nested = Case11_B.Nested()
    return checkAll(if (nested.compareTo(nested) == 0) "OK" else "FAIL")
}

fun platformCase12(): String {
    val a = Case12_B()
    return checkAll(with(a) { a.makeItem().decorated() })
}

fun platformCase13(): String {
    val nested = Case13_B.Nested()
    return checkAll(
        nested.text(),
        nested.takeList(nested.protoList),
        nested.applySelf { it.text() },
    )
}

fun platformCase14(): String = checkAll(Case14_B().applyToItem { it.name() })

fun platformCase15(): String = checkAll(Case15_B.First().secondsList().joinToString { it.text() })

fun platformCase16(): String = checkAll(Case16_B().prototypeL3.text())

fun platformCase17(): String = checkAll(Case17_B().makeHolder().describe(Case17_B().makeItem()))

fun platformCase18(): String = checkAll(Case18_B.Nested().selfOrNull(true)?.text() ?: "FAIL")

fun platformCase19(): String {
    val impl = Case19_B.Impl()
    return checkAll(impl.name(), impl.extra(), Case19_B().describeNamed(impl))
}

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
    verify("commonCase10", commonCase10())
    verify("commonCase11", commonCase11())
    verify("commonCase12", commonCase12())
    verify("commonCase13", commonCase13())
    verify("commonCase14", commonCase14())
    verify("commonCase15", commonCase15())
    verify("commonCase16", commonCase16())
    verify("commonCase17", commonCase17())
    verify("platformCase10", platformCase10())
    verify("platformCase11", platformCase11())
    verify("platformCase12", platformCase12())
    verify("platformCase13", platformCase13())
    verify("platformCase14", platformCase14())
    verify("platformCase15", platformCase15())
    verify("platformCase16", platformCase16())
    verify("platformCase17", platformCase17())
    verify("commonCase18", commonCase18())
    verify("commonCase19", commonCase19())
    verify("platformCase18", platformCase18())
    verify("platformCase19", platformCase19())

    return if (failed.isEmpty()) "OK" else "FAIL: " + failed.joinToString()
}
