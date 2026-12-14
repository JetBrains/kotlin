// RUN_PIPELINE_TILL: CODEGEN
// LANGUAGE: +RichErrors +ContextParameters
// WITH_STDLIB
// ISSUE: KT-92683

@file:OptIn(ExperimentalStdlibApi::class)

error class Err

@JvmInline
value class IC(val value: Int)

typealias IntOrErr = Int | Err
typealias ListOfUnion = List<Int | Err>

// Union types in the signature

@JvmExposeBoxed
fun unionParameter(x: Int | Err, ic: IC) {}

@JvmExposeBoxed
fun unionReturnType(ic: IC): Int | Err = ic.value

@JvmExposeBoxed
fun inlineClassInUnionReturnType(ic: IC): IC | Err = ic

@JvmExposeBoxed("unionWithNameBoxed")
fun unionWithName(x: Int | Err): IC = IC(1)

@JvmExposeBoxed
fun (Int | Err).unionReceiver(ic: IC) {}

context(c: Int | Err)
@JvmExposeBoxed
fun unionContextParameter(ic: IC) {}

@JvmExposeBoxed
fun unionVararg(vararg x: Int | Err, ic: IC) {}

@JvmExposeBoxed
fun nullableUnion(x: String? | Err, ic: IC) {}

// Nested union types

@JvmExposeBoxed
fun unionInList(x: List<Int | Err>, ic: IC) {}

@JvmExposeBoxed
fun unionInNullableList(x: List<Int | Err>?, ic: IC) {}

@JvmExposeBoxed
fun unionInMap(x: Map<String, Int | Err>, ic: IC) {}

@JvmExposeBoxed
fun unionInArray(x: Array<Int | Err>, ic: IC) {}

@JvmExposeBoxed
fun unionInFunctionType(cb: (Int | Err) -> Unit, ic: IC) {}

// Type aliases

@JvmExposeBoxed
fun unionTypeAlias(x: IntOrErr, ic: IC) {}

@JvmExposeBoxed
fun nestedUnionTypeAlias(x: ListOfUnion, ic: IC) {}

@JvmExposeBoxed
fun unionTypeAliasInArgument(x: List<IntOrErr>, ic: IC) {}

// Type parameters

@JvmExposeBoxed
fun <T : CharSequence | Err> unionUpperBound(x: T, ic: IC) {}

@JvmExposeBoxed
fun <T> unionWithTypeParameter(x: T | Err, ic: IC) {}

// Members, constructors, and accessors

class Members @JvmExposeBoxed constructor(x: Int | Err, ic: IC) {
    @JvmExposeBoxed
    fun member(x: Int | Err, ic: IC) {}
}

object Statics {
    @JvmStatic
    @JvmExposeBoxed
    fun static(x: Int | Err, ic: IC) {}
}

open class Base {
    open fun overridden(x: Int | Err, ic: IC) {}
}

class Derived : Base() {
    @JvmExposeBoxed
    override fun overridden(x: Int | Err, ic: IC) {}
}

@get:JvmExposeBoxed
val IC.unionGetter: Int | Err
    get() = 1

var IC.unionSetter: Int | Err
    get() = 1
    @JvmExposeBoxed set(v) {}

// The inline class is only inside the union

<!USELESS_JVM_EXPOSE_BOXED!>@JvmExposeBoxed<!>
fun inlineClassOnlyInUnion(x: IC | Err) {}

<!USELESS_JVM_EXPOSE_BOXED!>@JvmExposeBoxed<!>
fun inlineClassOnlyInNestedUnion(x: List<IC | Err>) {}

// No union types in the signature

class Holder(val v: Int | Err)

@JvmInline
value class UnionHolder(val v: Int | Err)

@JvmExposeBoxed
fun errorClass(e: Err, ic: IC) {}

@JvmExposeBoxed
fun errorClassReturnType(ic: IC): Err = Err()

@JvmExposeBoxed
fun unionInBody(ic: IC) {
    val r: Int | Err = ic.value
    println(r)
}

@JvmExposeBoxed
fun unionInClassProperty(h: Holder, ic: IC) {}

@JvmExposeBoxed
fun unionInValueClass(u: UnionHolder) {}

@JvmExposeBoxed
fun noUnion(x: List<Int>, y: Int?, z: Any?, ic: IC) {}

fun notAnnotated(x: List<Int | Err>, ic: IC) {}

/* GENERATED_FIR_TAGS: annotationUseSiteTargetFile, annotationUseSiteTargetPropertyGetter, classDeclaration,
classReference, funWithExtensionReceiver, functionDeclaration, functionDeclarationWithContext, functionalType, getter,
integerLiteral, localProperty, nullableType, objectDeclaration, primaryConstructor, propertyDeclaration,
propertyWithExtensionReceiver, setter, stringLiteral, typeAliasDeclaration, typeConstraint, typeParameter, vararg */
