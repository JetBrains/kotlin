// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +CompanionBlocks +CompanionExtensions +ContextParameters
// RENDER_DIAGNOSTICS_FULL_TEXT
// ISSUE: KT-90180

typealias Callback = () -> Unit
typealias SuspendCallback = suspend (Int) -> String
typealias ExtensionCallback = String.() -> Unit
typealias ContextCallback = context(String) () -> Unit
typealias NullableCallback = (() -> Unit)?
typealias ChainedCallback = Callback
typealias GenericCallback<T> = (T) -> Unit
typealias FunctionInterfaceAlias = Function0<Unit>

companion fun <!COMPANION_EXTENSION_ILLEGAL_RECEIVER!>Callback<!>.function() {}
companion val <!COMPANION_EXTENSION_ILLEGAL_RECEIVER!>Callback<!>.property: Int get() = 1
companion operator fun <!COMPANION_EXTENSION_ILLEGAL_RECEIVER!>Callback<!>.invoke(x: Int) {}
companion fun <!COMPANION_EXTENSION_ILLEGAL_RECEIVER!>SuspendCallback<!>.onSuspend() {}
companion fun <!COMPANION_EXTENSION_ILLEGAL_RECEIVER!>ExtensionCallback<!>.onExtension() {}
companion fun <!COMPANION_EXTENSION_ILLEGAL_RECEIVER!>ContextCallback<!>.onContext() {}
companion fun <!COMPANION_EXTENSION_ILLEGAL_RECEIVER!>NullableCallback<!>.onNullable() {}
companion fun <!COMPANION_EXTENSION_ILLEGAL_RECEIVER!>ChainedCallback<!>.onChained() {}
companion fun <!COMPANION_EXTENSION_ILLEGAL_RECEIVER!>GenericCallback<!>.onGeneric() {}
companion fun <!COMPANION_EXTENSION_ILLEGAL_RECEIVER, COMPANION_EXTENSION_RECEIVER_WITH_TYPE_ARGUMENTS!>GenericCallback<Int><!>.withTypeArgument() {}
companion fun <!COMPANION_EXTENSION_ILLEGAL_RECEIVER!>FunctionInterfaceAlias<!>.onFunctionInterface() {}

companion fun <!COMPANION_EXTENSION_RECEIVER_WITH_TYPE_ARGUMENTS!>(() -> Unit)<!>.direct() {}
companion fun <!COMPANION_EXTENSION_RECEIVER_WITH_TYPE_ARGUMENTS!>(suspend () -> Unit)<!>.directSuspend() {}

// Aliases to ordinary classes and interfaces stay legal
typealias StringListAlias = List<String>
typealias NullableStringAlias = String?

fun interface FunInterface {
    fun run()
}
typealias FunInterfaceAlias = FunInterface

interface FunctionSubtype : () -> Unit
typealias FunctionSubtypeAlias = FunctionSubtype

typealias FunctionSupertypeAlias = Function<Unit>

companion fun StringListAlias.legal1() {}
companion fun NullableStringAlias.legal2() {}
companion fun FunInterfaceAlias.legal3() {}
companion fun FunctionSubtypeAlias.legal4() {}
companion fun FunctionSupertypeAlias.legal5() {}
companion fun Function0.legal6() {}

// Regular extensions aren't affected
fun Callback.regularExtension() {}

/* GENERATED_FIR_TAGS: funWithExtensionReceiver, functionDeclaration, functionalType, getter, integerLiteral,
interfaceDeclaration, nullableType, propertyDeclaration, propertyWithExtensionReceiver, suspend, typeAliasDeclaration,
typeAliasDeclarationWithTypeParameter, typeParameter, typeWithContext, typeWithExtension */
