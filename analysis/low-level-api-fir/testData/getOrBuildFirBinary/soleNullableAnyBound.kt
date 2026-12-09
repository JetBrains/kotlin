// IGNORE_STANDALONE
// KT-91917
// `LLStandaloneFirElementByPsiElementChooser` expects the serialized sole bound `Any?`, which the decompiler omits
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtNamedFunction

fun <T : Any?> soleNullableAnyBound(x: T) {}
