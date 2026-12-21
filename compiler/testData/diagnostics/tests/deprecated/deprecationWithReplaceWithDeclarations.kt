// RUN_PIPELINE_TILL: CODEGEN
// RENDER_DIAGNOSTIC_ARGUMENTS
// ISSUE: KT-88875, KT-93029
// MODULE: m1
// FILE: J.java
public class J {
    @kotlin.Deprecated(message = "m", replaceWith = @kotlin.ReplaceWith(expression = "Bar()", imports = {"pkg.Bar"}))
    public static void old() {}
}

// FILE: m1.kt
val getterProp: Int
    @Deprecated("m", ReplaceWith("bar()", "pkg.bar")) get() = 1

class Ctor(val i: Int) {
    @Deprecated("m", ReplaceWith("Ctor(1)", "pkg.Ctor"))
    constructor() : this(0)
}

class Member {
    @Deprecated("m", ReplaceWith("bar()", "pkg.bar"))
    fun old() {}

    @Deprecated("m", ReplaceWith("this.add(other)", "pkg.add"))
    operator fun plus(other: Member): Member = this
}

@Deprecated("m", ReplaceWith("bar()", "pkg.bar"))
fun String.oldExt() {}

@Deprecated("m", ReplaceWith("newF<T>(x)", "pkg.newF"))
fun <T> oldF(x: T): T = x

enum class En {
    @Deprecated("m", ReplaceWith("En.B", "pkg.En"))
    A,
    B
}

@Deprecated("m", ReplaceWith("New", "pkg.New"))
annotation class OldAnn

@Deprecated("m", ReplaceWith("NewAlias", "pkg.NewAlias"))
typealias OldAlias = String

@<!DEPRECATION("annotation class OldAnn : Annotation;  m. Replace with 'New' and import 'pkg.New'.")!>OldAnn<!>
fun test1() {
    <!DEPRECATION("val getterProp: Int;  m. Replace with 'bar()' and import 'pkg.bar'.")!>getterProp<!>
    <!DEPRECATION("constructor(): Ctor;  m. Replace with 'Ctor(1)' and import 'pkg.Ctor'.")!>Ctor<!>()
    Member().<!DEPRECATION("fun old(): Unit;  m. Replace with 'bar()' and import 'pkg.bar'.")!>old<!>()
    val ref = Member::<!DEPRECATION("fun old(): Unit;  m. Replace with 'bar()' and import 'pkg.bar'.")!>old<!>
    Member() <!DEPRECATION("fun plus(other: Member): Member;  m. Replace with 'this.add(other)' and import 'pkg.add'.")!>+<!> Member()
    "".<!DEPRECATION("fun String.oldExt(): Unit;  m. Replace with 'bar()' and import 'pkg.bar'.")!>oldExt<!>()
    <!DEPRECATION("fun <T> oldF(x: T): T;  m. Replace with 'newF<T>(x)' and import 'pkg.newF'.")!>oldF<!>(1)
    En.<!DEPRECATION("enum entry A: En;  m. Replace with 'En.B' and import 'pkg.En'.")!>A<!>
    val a: <!DEPRECATION("typealias OldAlias = String;  m. Replace with 'NewAlias' and import 'pkg.NewAlias'.")!>OldAlias<!>? = null
    J.<!DEPRECATION("static fun old(): Unit;  m. Replace with 'Bar()' and import 'pkg.Bar'.")!>old<!>()
}

// MODULE: m2(m1)
@<!DEPRECATION("annotation class OldAnn : Annotation;  m. Replace with 'New' and import 'pkg.New'.")!>OldAnn<!>
fun test2() {
    <!DEPRECATION("val getterProp: Int;  m. Replace with 'bar()' and import 'pkg.bar'.")!>getterProp<!>
    <!DEPRECATION("constructor(): Ctor;  m. Replace with 'Ctor(1)' and import 'pkg.Ctor'.")!>Ctor<!>()
    Member().<!DEPRECATION("fun old(): Unit;  m. Replace with 'bar()' and import 'pkg.bar'.")!>old<!>()
    val ref = Member::<!DEPRECATION("fun old(): Unit;  m. Replace with 'bar()' and import 'pkg.bar'.")!>old<!>
    Member() <!DEPRECATION("fun plus(other: Member): Member;  m. Replace with 'this.add(other)' and import 'pkg.add'.")!>+<!> Member()
    "".<!DEPRECATION("fun String.oldExt(): Unit;  m. Replace with 'bar()' and import 'pkg.bar'.")!>oldExt<!>()
    <!DEPRECATION("fun <T> oldF(x: T): T;  m. Replace with 'newF<T>(x)' and import 'pkg.newF'.")!>oldF<!>(1)
    En.<!DEPRECATION("enum entry A: En;  m. Replace with 'En.B' and import 'pkg.En'.")!>A<!>
    val a: <!DEPRECATION("typealias OldAlias = String;  m. Replace with 'NewAlias' and import 'pkg.NewAlias'.")!>OldAlias<!>? = null
    J.<!DEPRECATION("static fun old(): Unit;  m. Replace with 'Bar()' and import 'pkg.Bar'.")!>old<!>()
}

/* GENERATED_FIR_TAGS: additiveExpression, annotationDeclaration, callableReference, classDeclaration, enumDeclaration,
enumEntry, funWithExtensionReceiver, functionDeclaration, getter, integerLiteral, javaFunction, localProperty,
nullableType, primaryConstructor, propertyDeclaration, secondaryConstructor, stringLiteral, thisExpression,
typeAliasDeclaration, typeParameter */
