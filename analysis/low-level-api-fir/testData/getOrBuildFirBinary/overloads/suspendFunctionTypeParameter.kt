// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtNamedFunction
// DECLARATION_INDEX: 1

@JvmName("overloadNonSuspend")
fun overload(p: () -> Unit) {}

@JvmName("overloadSuspend")
fun overload(p: suspend () -> Unit) {}
