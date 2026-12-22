// RUN_PIPELINE_TILL: CODEGEN
// WITH_STDLIB

import lombok.AccessLevel
import lombok.Builder
import lombok.Singular

enum class E1 @Builder constructor(val id: Int) { A(1) }

enum class E2(val id: Int) { A(1); @Builder constructor() : this(0) }

enum class E3(val id: Int) { A(1); @Builder constructor(s: String) : this(s.length) }

enum class E4() { A; @Builder constructor(name: String, ordinal: Int) : this() }

enum class E5 { A; @Builder constructor() }

enum class E6 {
    A { override fun f() = 1 };

    @Builder constructor()

    abstract fun f(): Int
}

enum class E7 { A {}; @Builder constructor() }

enum class E8 { A; @Builder constructor(); companion object }

class Outer9 { enum class E9 { A; @Builder constructor() } }

interface I10
enum class E10 : I10 { A; @Builder constructor() }

enum class E11 { A; @Builder(builderMethodName = "make", buildMethodName = "done") constructor() }

enum class E12(val id: Int) { A(1); @Builder(toBuilder = true) constructor(id: Long) : this(id.toInt()) }

enum class E13 {
    A;

    @Builder(access = AccessLevel.PRIVATE)
    constructor()

    companion object {
        fun make() = builder().build()
    }
}

enum class E14(val id: Int) {
    A(1);

    @Builder(builderMethodName = "b1", builderClassName = "B1")
    constructor() : this(0)

    @Builder(builderMethodName = "b2", builderClassName = "B2")
    constructor(s: String) : this(s.length)
}

enum class E15(val xs: List<String>) {
    A(listOf());

    @Builder
    constructor(@Singular ys: List<String>, n: Int) : this(ys)
}

data class Pair25(val a: Int, val b: String)

enum class E24 { A, B; companion object { @Builder fun pick(name: String): E24 = valueOf(name) } }

enum class E25 { A; @Builder fun make(a: Int, b: String): Pair25 = Pair25(a, b) }

fun testEnumBuilders() {
    E1.builder().id(5).build()
    E2.builder().build()
    E3.builder().s("abc").build()
    E4.builder().name("FAKE").ordinal(7).build()
    E5.builder()
    E6.builder().build()
    E7.builder().build()
    E8.builder().build()
    Outer9.E9.builder().build()
    E10.builder().build()
    E11.make().done()
    E12.A.toBuilder().id(2L).build()
    E13.make()
    E14.b2().s("x").build()
    E15.builder().y("a").n(1).build()

    E24.builder().name("B").build()
    E25.A.builder().a(1).b("x").build()
}

/* GENERATED_FIR_TAGS: classDeclaration, enumDeclaration, enumEntry, functionDeclaration, integerLiteral,
interfaceDeclaration, javaProperty, nestedClass, objectDeclaration, primaryConstructor, propertyDeclaration,
secondaryConstructor, stringLiteral */
