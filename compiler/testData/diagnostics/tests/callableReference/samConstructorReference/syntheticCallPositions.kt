// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92622
// WITH_STDLIB
// LANGUAGE: +CollectionLiterals

// SAM constructor references resolved via other synthetic functions: `equals(x: Any?, y: Any?)` for `==` and `!=`,
// and `accept(p: <expected type>)` for references and lambdas outside call arguments, where the checkers of these
// positions report the type mismatch. In a collection literal, a reference is an argument of the implicit `of` call.

fun interface F { fun run() }

fun e1(a: Int) = <!EQUALITY_NOT_APPLICABLE!>a == ::F<!>
fun e2(a: Int) = <!EQUALITY_NOT_APPLICABLE!>::F != a<!>
fun e3() = ::F == ::F
fun e4(a: F) = a == F {}

var v: Int = 0
fun r1() { v = ::<!ASSIGNMENT_TYPE_MISMATCH!>F<!> }
fun r2(x: Int = ::<!INITIALIZER_TYPE_MISMATCH!>F<!>) {}
val r3: () -> Int = { <!RETURN_TYPE_MISMATCH!>::F<!> }
val r4: (String) -> F = { <!RETURN_TYPE_MISMATCH!>::F<!> }
val r5: F = ::<!INITIALIZER_TYPE_MISMATCH!>F<!>
val r6: Set<Int> = [::<!INAPPLICABLE_CANDIDATE!>F<!>]
val r7: List<F> = [F {}, ::<!INAPPLICABLE_CANDIDATE!>F<!>]

/* GENERATED_FIR_TAGS: assignment, callableReference, equalityExpression, functionDeclaration, functionalType,
integerLiteral, interfaceDeclaration, lambdaLiteral, propertyDeclaration */
