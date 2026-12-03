// LL_FIR_DIVERGENCE
// KT-91920, KT-91352 the attributes of annotation aliases depend on whether the alias is already resolved
// LL_FIR_DIVERGENCE
// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
error class E1

typealias UV = UnsafeVariance
typealias Ext = ExtensionFunctionType

// The expansions with a union are resolved again during the SUPER_TYPES phase, the ones without a union are not
typealias Sink<T> = (@UV T) -> String | E1
typealias PlainSink<T> = (@UV T) -> String

interface Variance<out T> {
    fun sink(): Sink<<!TYPE_VARIANCE_CONFLICT_IN_EXPANDED_TYPE!>T<!>>
    fun plainSink(): PlainSink<<!TYPE_VARIANCE_CONFLICT_IN_EXPANDED_TYPE!>T<!>>
}

typealias ExtensionUnion = @Ext Function1<String, Unit> | E1
typealias ExtensionPlain = @Ext Function1<String, Unit>

// An annotation written through a chain of type aliases
typealias UV0 = UnsafeVariance
typealias UV1 = UV0
typealias UV2 = UV1

typealias ChainSink<T> = (@UV2 T) -> String

interface ChainVariance<out T> {
    fun sink(): ChainSink<<!TYPE_VARIANCE_CONFLICT_IN_EXPANDED_TYPE!>T<!>>
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, functionalType, interfaceDeclaration, nullableType, out,
typeAliasDeclaration, typeAliasDeclarationWithTypeParameter, typeParameter */
