// WITH_STDLIB
// ISSUE: KT-91070

// Here are 22 Int parameters. Syntehtic Continuation parameter raises the runtime arity to 23, requiring FunctionN<? extends Object>.
fun foo(<caret>p: suspend (Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int, Int) -> Unit) {}
