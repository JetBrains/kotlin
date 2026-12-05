// RUN_PIPELINE_TILL: FRONTEND
// FIR_DUMP
// IGNORE_NON_REVERSED_RESOLVE: KT-91920, KT-91352 the attributes of annotation aliases depend on whether the alias is already resolved
// FILE: a.kt
error class E1

// The annotation aliases are declared in a later file
typealias Sink<T> = (@UV T) -> String | E1
typealias PlainSink<T> = (@UV T) -> String

interface Variance<out T> {
    fun sink(): Sink<<!TYPE_VARIANCE_CONFLICT_IN_EXPANDED_TYPE!>T<!>>
    fun plainSink(): PlainSink<<!TYPE_VARIANCE_CONFLICT_IN_EXPANDED_TYPE!>T<!>>
}

typealias ExtensionUnion = @Ext Function1<String, Unit> | E1
typealias ExtensionPlain = @Ext Function1<String, Unit>

class Cov<out X>
class Contra<in X>
class Two<out A, out B>

// The same type comes first without the annotation alias and then through it, an alias used nowhere else
typealias Both<T> = Two<Cov<T>, Contra<@RepeatedUV T>>
typealias ExtensionPair = Two<Function1<String, Unit>, @RepeatedExt Function1<String, Unit>>

interface RepeatedVariance<out T> {
    fun both(): <!TYPE_VARIANCE_CONFLICT_ERROR!>Both<T><!>
}

// FILE: b.kt
typealias UV = UnsafeVariance
typealias Ext = ExtensionFunctionType
typealias RepeatedUV = UnsafeVariance
typealias RepeatedExt = ExtensionFunctionType

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, functionalType, interfaceDeclaration, nullableType, out,
typeAliasDeclaration, typeAliasDeclarationWithTypeParameter, typeParameter */
