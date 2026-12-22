// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92950

fun g(x: Any = fun <T : Any> a() = 0) {}
