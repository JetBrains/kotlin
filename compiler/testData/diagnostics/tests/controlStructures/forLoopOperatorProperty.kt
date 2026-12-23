// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92932
// LANGUAGE_FEATURE_TOGGLED: ReportMissingErrorsOnForLoopOperatorCalls
class MemberIterator(val iterator: Iterator<Int>)

fun testMemberIterator(c: MemberIterator) {
    for (x in <!FUNCTION_EXPECTED!>c<!>) {}
}

class ExtensionIterator
val ExtensionIterator.iterator: Iterator<Int> get() = null!!

fun testExtensionIterator(c: ExtensionIterator) {
    for (x in <!FUNCTION_EXPECTED!>c<!>) {}
}

class HasNextProperty {
    val hasNext = false
    operator fun next() = 1
}
class WithHasNextProperty {
    operator fun iterator() = HasNextProperty()
}

fun testHasNext(c: WithHasNextProperty) {
    for (x in <!FUNCTION_EXPECTED!>c<!>) {}
}

class NextProperty {
    operator fun hasNext() = false
    val next = 1
}
class WithNextProperty {
    operator fun iterator() = NextProperty()
}

fun testNext(c: WithNextProperty) {
    for (x in <!FUNCTION_EXPECTED!>c<!>) {}
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, forLoop, functionDeclaration, getter, integerLiteral,
localProperty, primaryConstructor, propertyDeclaration, propertyWithExtensionReceiver */
