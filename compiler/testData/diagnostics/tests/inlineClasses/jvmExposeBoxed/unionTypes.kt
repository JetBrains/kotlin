// RUN_PIPELINE_TILL: FRONTEND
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

<!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!>
fun unionParameter(x: Int | Err, ic: IC) {}

<!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!>
fun unionReturnType(ic: IC): Int | Err = ic.value

<!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!>
fun inlineClassInUnionReturnType(ic: IC): IC | Err = ic

<!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed("unionWithNameBoxed")<!>
fun unionWithName(x: Int | Err): IC = IC(1)

<!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!>
fun (Int | Err).unionReceiver(ic: IC) {}

context(c: Int | Err)
<!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!>
fun unionContextParameter(ic: IC) {}

<!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!>
fun unionVararg(vararg x: Int | Err, ic: IC) {}

<!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!>
fun nullableUnion(x: String? | Err, ic: IC) {}

// Nested union types

<!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!>
fun unionInList(x: List<Int | Err>, ic: IC) {}

<!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!>
fun unionInNullableList(x: List<Int | Err>?, ic: IC) {}

<!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!>
fun unionInMap(x: Map<String, Int | Err>, ic: IC) {}

<!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!>
fun unionInArray(x: Array<Int | Err>, ic: IC) {}

<!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!>
fun unionInFunctionType(cb: (Int | Err) -> Unit, ic: IC) {}

// Type aliases

<!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!>
fun unionTypeAlias(x: IntOrErr, ic: IC) {}

<!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!>
fun nestedUnionTypeAlias(x: ListOfUnion, ic: IC) {}

<!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!>
fun unionTypeAliasInArgument(x: List<IntOrErr>, ic: IC) {}

// Type parameters

<!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!>
fun <T : CharSequence | Err> unionUpperBound(x: T, ic: IC) {}

<!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!>
fun <T> unionWithTypeParameter(x: T | Err, ic: IC) {}

// Members, constructors, and accessors

class Members <!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!> constructor(x: Int | Err, ic: IC) {
    <!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!>
    fun member(x: Int | Err, ic: IC) {}
}

object Statics {
    @JvmStatic
    <!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!>
    fun static(x: Int | Err, ic: IC) {}
}

open class Base {
    open fun overridden(x: Int | Err, ic: IC) {}
}

class Derived : Base() {
    <!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!>
    override fun overridden(x: Int | Err, ic: IC) {}
}

<!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@get:JvmExposeBoxed<!>
val IC.unionGetter: Int | Err
    get() = 1

var IC.unionSetter: Int | Err
    get() = 1
    <!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!> set(v) {}

// The inline class is only inside the union

<!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!>
fun inlineClassOnlyInUnion(x: IC | Err) {}

<!JVM_EXPOSE_BOXED_CANNOT_EXPOSE_UNION_TYPE!>@JvmExposeBoxed<!>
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
