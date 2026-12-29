// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92622
// WITH_STDLIB
// LATEST_LV_DIFFERENCE

fun interface F { fun run() }
fun foo(f: Int) {}

class C
fun t1() = foo(::<!INAPPLICABLE_CANDIDATE!>C<!>)
fun g() {}
fun t2() = foo(::<!INAPPLICABLE_CANDIDATE!>g<!>)
fun t3() = foo(::<!NONE_APPLICABLE!>StringBuilder<!>)
interface I { fun run() }
fun t4() = foo(::<!UNRESOLVED_REFERENCE!>I<!>)

// SAM constructor reference outside an argument position
val p1: Int = ::<!INITIALIZER_TYPE_MISMATCH!>F<!>
fun t5(): Int = <!RETURN_TYPE_MISMATCH!>::F<!>
fun <T> id(t: T): T = t
fun t6(): Int = <!RETURN_TYPE_MISMATCH!>id(::F)<!>
annotation class A(val i: Int)
@A(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>::<!INAPPLICABLE_CANDIDATE!>F<!><!>) fun t7() {}

// reference wrapped in if / elvis / !! / try
fun t8(c: Boolean) = foo(<!ARGUMENT_TYPE_MISMATCH!>if (c) ::F else 1<!>)
fun t9() = foo(<!ARGUMENT_TYPE_MISMATCH!><!USELESS_ELVIS_LEFT_IS_NULL!>null ?:<!> ::F<!>)
fun t10() = foo(<!ARGUMENT_TYPE_MISMATCH!>(::F)<!NOT_NULL_ASSERTION_ON_CALLABLE_REFERENCE!>!!<!><!>)
fun t11() = foo(<!ARGUMENT_TYPE_MISMATCH!>try { ::F } finally {}<!>)

// overloads and inference
fun ov(f: Int) {}
fun ov(f: String) {}
fun t12() = <!NONE_APPLICABLE!>ov<!>(::F)
fun <T : Number> num(t: T) {}
fun t13() = <!CANNOT_INFER_PARAMETER_TYPE!>num<!>(::<!INAPPLICABLE_CANDIDATE!>F<!>)
fun t14() = listOf(1).<!CANNOT_INFER_PARAMETER_TYPE!>map<!>(::<!INAPPLICABLE_CANDIDATE!>F<!>)

// member and top-level foo(Int)
class Y { fun foo(f: Int) {}; fun t26() = <!NONE_APPLICABLE!>foo<!>(::F) }

// SAM constructor calls
fun interface G<T> { fun r(t: T) }
fun t15() = foo(<!ARGUMENT_TYPE_MISMATCH!>F {}<!>)
fun t16() = F(<!ARGUMENT_TYPE_MISMATCH!>1<!>)
fun t17() = <!NO_VALUE_FOR_PARAMETER!>F<!>()
fun t18() = F({}, <!TOO_MANY_ARGUMENTS!>{}<!>)
fun t19() = G<String> { <!EXPECTED_PARAMETER_TYPE_MISMATCH!>t: Int<!> -> }

/* GENERATED_FIR_TAGS: annotationDeclaration, callableReference, checkNotNullCall, classDeclaration, elvisExpression,
functionDeclaration, ifExpression, integerLiteral, interfaceDeclaration, lambdaLiteral, nullableType, primaryConstructor,
propertyDeclaration, tryExpression, typeConstraint, typeParameter */
