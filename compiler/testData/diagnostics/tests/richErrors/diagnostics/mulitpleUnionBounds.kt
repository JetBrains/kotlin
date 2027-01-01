// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92281
// RENDER_DIAGNOSTIC_ARGUMENTS
// WITH_STDLIB
fun <
    <!BOUNDED_BY_UNION_MULTIPLE_BOUNDS("T; CharSequence | RichError")!>T<!>
> test1() where
    T : CharSequence | RichError,
    T : Comparable<*> | RichError
{}

fun <
    <!BOUNDED_BY_UNION_MULTIPLE_BOUNDS("T; CharSequence | RichError")!>T<!>,
    R,
> test2() where
    T : <!BOUNDS_NOT_ALLOWED_IF_BOUNDED_BY_TYPE_PARAMETER!>CharSequence | RichError<!>,
    T : R,
    R : Comparable<*> | RichError
{}

@kotlin.jvm.JvmSynthetic
fun <
    <!BOUNDED_BY_UNION_MULTIPLE_BOUNDS("T; CharSequence | RichError")!>T<!>,
    R,
> test3() where
    T : CharSequence | RichError,
    T : R,
    R : Comparable<*> | RichError
{}

inline fun <
    <!BOUNDED_BY_UNION_MULTIPLE_BOUNDS("T; CharSequence | RichError")!>T<!>,
    reified R,
> test4() where
    T : CharSequence | RichError,
    T : R,
    R : Comparable<*> | RichError
{}

class Box<<!BOUNDED_BY_UNION_MULTIPLE_BOUNDS("T; CharSequence | RichError")!>T<!>>(val t: T) where  T : CharSequence | RichError, T : Comparable<*> | RichError

fun <<!BOUNDED_BY_UNION_MULTIPLE_BOUNDS("T; R (of fun <T : CharSequence, R | RichError, R : RichError> foo) | RichError")!>T<!>, R : RichError> foo() where T : CharSequence, T : R | RichError {}

/* GENERATED_FIR_TAGS: functionDeclaration, typeConstraint, typeParameter */
