// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtNamedFunction
// DECLARATION_INDEX: 0

@JvmName("overloadNonSuspend")
fun overload(p: () -> Unit) {}

@JvmName("overloadSuspend")
fun overload(p: suspend () -> Unit) {}
