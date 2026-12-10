// QUERY: annotations
// ISSUE: KT-92231
annotation class KtVarargAfterParameter(val a: Int, vararg val value: String)

@KtVarargAfterParameter
class <caret>Foo
