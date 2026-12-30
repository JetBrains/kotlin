// RUN_PIPELINE_TILL: CODEGEN
// LANGUAGE: +ContextParameters
// ISSUE: KT-89465

interface ContextParameterType
interface OtherContextParameterType
interface ReturnType

// top-level callables

context(ctx: ContextParameterType) <!CONTEXTUAL_OVERLOAD_SHADOWED!>fun validTopLevelFunction(): ReturnType<!> = null!!
fun validTopLevelFunction(): ReturnType = null!!

// member callables

class ReceiverType {
    context(ctx: ContextParameterType) <!CONTEXTUAL_OVERLOAD_SHADOWED!>fun validMemberFunction(): ReturnType<!> = null!!
    fun validMemberFunction(): ReturnType = null!!

    context(ctx: ContextParameterType) <!CONTEXTUAL_OVERLOAD_SHADOWED!>val validMemberProperty: ReturnType<!> get() = null!!
    val validMemberProperty: ReturnType get() = null!!

    context(ctx: ContextParameterType, other: OtherContextParameterType) <!CONTEXTUAL_OVERLOAD_SHADOWED!>fun threeOverloads(): ReturnType<!> = null!!
    context(ctx: ContextParameterType) <!CONTEXTUAL_OVERLOAD_SHADOWED!>fun threeOverloads(): ReturnType<!> = null!!
    fun threeOverloads(): ReturnType = null!!
}

object ObjectType {
    context(ctx: ContextParameterType) <!CONTEXTUAL_OVERLOAD_SHADOWED!>fun validObjectFunction(): ReturnType<!> = null!!
    fun validObjectFunction(): ReturnType = null!!
}

interface InterfaceType {
    context(ctx: ContextParameterType) <!CONTEXTUAL_OVERLOAD_SHADOWED!>fun validInterfaceFunction(): ReturnType<!>
    fun validInterfaceFunction(): ReturnType
}

// local callables

fun localScope() {
    context(ctx: ContextParameterType) <!CONTEXTUAL_OVERLOAD_SHADOWED!>fun validLocalFunction(): ReturnType<!> = null!!
    fun validLocalFunction(): ReturnType = null!!

    class LocalClass {
        context(ctx: ContextParameterType) <!CONTEXTUAL_OVERLOAD_SHADOWED!>fun validLocalClassFunction(): ReturnType<!> = null!!
        fun validLocalClassFunction(): ReturnType = null!!
    }
}

// inherited callables

open class BaseWithContextual {
    context(ctx: ContextParameterType) fun inherited(): ReturnType = null!!
}

class DerivedWithoutContext : BaseWithContextual() {
    fun inherited(): ReturnType = null!!
}

open class BaseWithoutContext {
    fun inherited(): ReturnType = null!!
}

class DerivedWithContextual : BaseWithoutContext() {
    context(ctx: ContextParameterType) fun inherited(): ReturnType = null!!
}

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, functionDeclaration, functionDeclarationWithContext, getter,
interfaceDeclaration, localClass, localFunction, objectDeclaration, propertyDeclaration, propertyDeclarationWithContext */
