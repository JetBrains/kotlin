// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB

import lombok.AccessLevel
import lombok.Builder
import lombok.Singular

enum class E1 <!ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS!>@Builder<!> constructor(val id: Int) { A(1) }

enum class E2(val id: Int) { A(1); <!ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS!>@Builder<!> constructor() : this(0) }

enum class E3(val id: Int) { A(1); <!ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS!>@Builder<!> constructor(s: String) : this(s.length) }

enum class E4() { A; <!ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS!>@Builder<!> constructor(name: String, ordinal: Int) : this() }

enum class E5 { A; <!ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS!>@Builder<!> constructor() }

enum class E6 {
    A { override fun f() = 1 };

    <!ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS!>@Builder<!> constructor()

    abstract fun f(): Int
}

enum class E7 { A {}; <!ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS!>@Builder<!> constructor() }

enum class E8 { A; <!ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS!>@Builder<!> constructor(); companion object }

class Outer9 { enum class E9 { A; <!ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS!>@Builder<!> constructor() } }

interface I10
enum class E10 : I10 { A; <!ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS!>@Builder<!> constructor() }

enum class E11 { A; <!ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS!>@Builder(builderMethodName = "make", buildMethodName = "done")<!> constructor() }

enum class E12(val id: Int) { A(1); <!ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS!>@Builder(toBuilder = true)<!> constructor(id: Long) : this(id.toInt()) }

enum class E13 {
    A;

    <!ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS!>@Builder(access = AccessLevel.PRIVATE)<!>
    constructor()

    companion object {
        fun make() = <!UNRESOLVED_REFERENCE!>builder<!>().build()
    }
}

enum class E14(val id: Int) {
    A(1);

    <!ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS!>@Builder(builderMethodName = "b1", builderClassName = "B1")<!>
    constructor() : this(0)

    <!ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS!>@Builder(builderMethodName = "b2", builderClassName = "B2")<!>
    constructor(s: String) : this(s.length)
}

enum class E15(val xs: List<String>) {
    A(listOf());

    <!ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS!>@Builder<!>
    constructor(@Singular ys: List<String>, n: Int) : this(ys)
}

data class Pair25(val a: Int, val b: String)

enum class E24 { A, B; companion object { @Builder fun pick(name: String): E24 = valueOf(name) } }

enum class E25 { A; @Builder fun make(a: Int, b: String): Pair25 = Pair25(a, b) }

fun testEnumBuilders() {
    E1.<!UNRESOLVED_REFERENCE!>builder<!>().id(5).build()
    E2.<!UNRESOLVED_REFERENCE!>builder<!>().build()
    E3.<!UNRESOLVED_REFERENCE!>builder<!>().s("abc").build()
    E4.<!UNRESOLVED_REFERENCE!>builder<!>().name("FAKE").ordinal(7).build()
    E5.<!UNRESOLVED_REFERENCE!>builder<!>()
    E6.<!UNRESOLVED_REFERENCE!>builder<!>().build()
    E7.<!UNRESOLVED_REFERENCE!>builder<!>().build()
    E8.<!UNRESOLVED_REFERENCE!>builder<!>().build()
    Outer9.E9.<!UNRESOLVED_REFERENCE!>builder<!>().build()
    E10.<!UNRESOLVED_REFERENCE!>builder<!>().build()
    E11.<!UNRESOLVED_REFERENCE!>make<!>().done()
    E12.A.<!UNRESOLVED_REFERENCE!>toBuilder<!>().id(2L).build()
    E13.make()
    E14.<!UNRESOLVED_REFERENCE!>b2<!>().s("x").build()
    E15.<!UNRESOLVED_REFERENCE!>builder<!>().y("a").n(1).build()

    E24.builder().name("B").build()
    E25.A.builder().a(1).b("x").build()
}

/* GENERATED_FIR_TAGS: classDeclaration, enumDeclaration, enumEntry, functionDeclaration, integerLiteral,
interfaceDeclaration, javaProperty, nestedClass, objectDeclaration, primaryConstructor, propertyDeclaration,
secondaryConstructor, stringLiteral */
