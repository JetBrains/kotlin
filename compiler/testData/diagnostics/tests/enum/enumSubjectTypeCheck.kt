// RUN_PIPELINE_TILL: CODEGEN
// See KT-14705

enum class En { A, B, C }

fun foo() {
    // nullable variable
    val en2: Any? = En.A
    if (en2 is En) {
        when (en2) {
            En.A -> {}
            En.B -> {}
            En.C -> {}
        }
    }

    // not nullable variable
    val en1: Any = En.A
    if (en1 is En) {
        when (en1) {
            En.A -> {}
            En.B -> {}
            En.C -> {}
        }
    }
}

enum class En2 { D, E, F }

fun useEn(x: En) = x
fun useEn2(x: En2) = x

fun bar(x: Any) {
    if (x is En && <!IMPOSSIBLE_IS_CHECK_WARNING!>x is En2<!>) {
        when (x) {
            <!INCOMPATIBLE_ENUM_COMPARISON!>En.A<!> -> useEn(x)
            <!INCOMPATIBLE_ENUM_COMPARISON!>En2.D<!> -> useEn2(x)
            else -> {}
        }
    }
}

/* GENERATED_FIR_TAGS: andExpression, enumDeclaration, enumEntry, equalityExpression, functionDeclaration, ifExpression,
intersectionType, isExpression, localProperty, nullableType, propertyDeclaration, smartcast, whenExpression,
whenWithSubject */
