// QUERY: annotations
// ISSUE: KT-92231
// FILE: JavaArray.java
public @interface JavaArray {
    String[] value();
}

// FILE: JavaArrayWithDefault.java
public @interface JavaArrayWithDefault {
    String[] value() default {"foo"};
}

// FILE: JavaArrayBeforeParameter.java
public @interface JavaArrayBeforeParameter {
    String[] value();
    int a();
}

// FILE: Test.kt
annotation class KtVararg(vararg val value: String)
annotation class KtVarargWithParentheses(vararg val value: String)
annotation class KtVarargWithDefault(vararg val value: String = ["foo"])
annotation class KtVarargAfterParameter(val a: Int, vararg val value: String)
annotation class KtVarargBeforeParameter(vararg val value: String, val a: Int)
annotation class KtVarargForAlias(vararg val value: String)

typealias KtVarargAlias = KtVarargForAlias

@KtVararg
@KtVarargWithParentheses()
@KtVarargWithDefault
@KtVarargAfterParameter(1)
@KtVarargBeforeParameter(a = 1)
@KtVarargAlias
@JavaArray
@JavaArrayWithDefault
@JavaArrayBeforeParameter(a = 1)
class <caret>Foo
