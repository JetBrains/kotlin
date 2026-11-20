// RUN_PIPELINE_TILL: CODEGEN
// FIR_DUMP
error class E1

typealias UV = UnsafeVariance
typealias Ext = ExtensionFunctionType

// Both expansions are resolved again during the SUPER_TYPES phase: one for its union, the other for its annotation alias
typealias Sink<T> = (@UV T) -> String | E1
typealias PlainSink<T> = (@UV T) -> String

interface Variance<out T> {
    fun sink(): Sink<T>
    fun plainSink(): PlainSink<T>
}

typealias ExtensionUnion = @Ext Function1<String, Unit> | E1
typealias ExtensionPlain = @Ext Function1<String, Unit>

// An annotation written through a chain of type aliases
typealias UV0 = UnsafeVariance
typealias UV1 = UV0
typealias UV2 = UV1

typealias ChainSink<T> = (@UV2 T) -> String

interface ChainVariance<out T> {
    fun sink(): ChainSink<T>
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, functionalType, interfaceDeclaration, nullableType, out,
typeAliasDeclaration, typeAliasDeclarationWithTypeParameter, typeParameter */
