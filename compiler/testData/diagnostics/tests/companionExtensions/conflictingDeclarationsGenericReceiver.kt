// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +CompanionBlocks +CompanionExtensions
// WITH_STDLIB
// ISSUE: KT-91478

// FILE: a.kt
class G01<T>
companion <!CONFLICTING_OVERLOADS!>fun G01.a01()<!> {}
companion <!CONFLICTING_OVERLOADS!>fun G01.a01()<!> {}

interface I02<A, B>
companion <!CONFLICTING_OVERLOADS!>fun I02.a02()<!> {}
companion <!CONFLICTING_OVERLOADS!>fun I02.a02()<!> {}

companion <!CONFLICTING_OVERLOADS!>fun List.a03()<!> {}
companion <!CONFLICTING_OVERLOADS!>fun List.a03()<!> {}

companion <!CONFLICTING_OVERLOADS!>fun Array.a04()<!> {}
companion <!CONFLICTING_OVERLOADS!>fun Array.a04()<!> {}

class O05<T> { inner class N }
companion <!CONFLICTING_OVERLOADS!>fun O05.N.a05()<!> {}
companion <!CONFLICTING_OVERLOADS!>fun O05.N.a05()<!> {}

class G06<T>
typealias T06<T> = G06<T>
companion <!CONFLICTING_OVERLOADS!>fun G06.a06()<!> {}
companion <!CONFLICTING_OVERLOADS!>fun T06.a06()<!> {}

class G07<T>
companion val G07.<!REDECLARATION!>p07<!>: Int get() = 1
companion val G07.<!REDECLARATION!>p07<!>: Int get() = 1

class G08<T>
companion <!CONFLICTING_OVERLOADS!>fun <T> G08.a08()<!> {}
companion <!CONFLICTING_OVERLOADS!>fun <T> G08.a08()<!> {}

class G09<T>
companion <!CONFLICTING_OVERLOADS!>fun G09.a09(): Int<!> = 1
companion <!CONFLICTING_OVERLOADS!>fun G09.a09(): String<!> = ""

class G10<T>
@JvmName("x10a") companion <!CONFLICTING_OVERLOADS!>fun G10.a10()<!> {}
@JvmName("x10b") companion <!CONFLICTING_OVERLOADS!>fun G10.a10()<!> {}

class G11<T>
typealias T11 = G11<Int>
companion <!CONFLICTING_OVERLOADS!>fun T11.a11()<!> {}
companion <!CONFLICTING_OVERLOADS!>fun T11.a11()<!> {}

class G12<T>
companion <!CONFLICTING_OVERLOADS!>fun G12.a12()<!> {}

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
companion <!CONFLICTING_OVERLOADS!>fun G12.a12()<!> {}

/* GENERATED_FIR_TAGS: classDeclaration, funWithExtensionReceiver, functionDeclaration, getter, integerLiteral,
interfaceDeclaration, nullableType, propertyDeclaration, propertyWithExtensionReceiver, stringLiteral,
typeAliasDeclaration, typeAliasDeclarationWithTypeParameter, typeParameter */
