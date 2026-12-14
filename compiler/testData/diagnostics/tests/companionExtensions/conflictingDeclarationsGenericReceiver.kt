// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +CompanionBlocks +CompanionExtensions
// WITH_STDLIB
// ISSUE: KT-91478

// FILE: a.kt
class G01<T>
companion fun G01.a01() {}
companion fun G01.a01() {}

interface I02<A, B>
companion fun I02.a02() {}
companion fun I02.a02() {}

companion fun List.a03() {}
companion fun List.a03() {}

companion fun Array.a04() {}
companion fun Array.a04() {}

class O05<T> { inner class N }
companion fun O05.N.a05() {}
companion fun O05.N.a05() {}

class G06<T>
typealias T06<T> = G06<T>
companion fun G06.a06() {}
companion fun T06.a06() {}

class G07<T>
companion val G07.p07: Int get() = 1
companion val G07.p07: Int get() = 1

class G08<T>
companion fun <T> G08.a08() {}
companion fun <T> G08.a08() {}

class G09<T>
companion fun G09.a09(): Int = 1
companion fun G09.a09(): String = ""

class G10<T>
@JvmName("x10a") companion fun G10.a10() {}
@JvmName("x10b") companion fun G10.a10() {}

class G11<T>
typealias T11 = G11<Int>
companion <!CONFLICTING_OVERLOADS!>fun T11.a11()<!> {}
companion <!CONFLICTING_OVERLOADS!>fun T11.a11()<!> {}

class G12<T>
companion fun G12.a12() {}

// No conflicts below

class G20<T>
companion fun G20.a20(x: Int) {}
companion fun G20.a20(x: String) {}

class G21<T>
companion fun G21.a21() {}
fun G21<Int>.a21() {}

class G22<T>
class G23<T>
companion fun G22.a22() {}
companion fun G23.a22() {}

// FILE: b.kt
companion fun G12.a12() {}

/* GENERATED_FIR_TAGS: classDeclaration, funWithExtensionReceiver, functionDeclaration, getter, integerLiteral,
interfaceDeclaration, nullableType, propertyDeclaration, propertyWithExtensionReceiver, stringLiteral,
typeAliasDeclaration, typeAliasDeclarationWithTypeParameter, typeParameter */
