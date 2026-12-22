// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-93005

class C {
    operator fun getValue(x: Any?, y: Any?): Int = 0
}

class MemberProperty {
    val provideDelegate: (Any?, Any?) -> C = { _, _ -> C() }
}

class ExtensionProperty
val ExtensionProperty.provideDelegate: (Any?, Any?) -> C get() = { _, _ -> C() }

class Invokable
operator fun Invokable.invoke(x: Any?, y: Any?): C = C()

class PropertyWithExtensionInvoke {
    val provideDelegate: Invokable = Invokable()
}

class Generic<T>(val value: T)
class GenericDelegate<T>(val value: T) {
    operator fun getValue(x: Any?, y: Any?): T = value
}
val <T> Generic<T>.provideDelegate: (Any?, Any?) -> GenericDelegate<T> get() = { _, _ -> GenericDelegate(value) }

val topLevel by MemberProperty()

class Member {
    val member by MemberProperty()
}

fun local() {
    val a by MemberProperty()
    val b: Int by MemberProperty()
    val c by ExtensionProperty()
    val d by PropertyWithExtensionInvoke()
    val e by Generic("")
    e.length
}

fun extensionFunctionType() {
    val provideDelegate: String.(Any?, Any?) -> C = { _, _ -> C() }
    val a by ""
}

/* GENERATED_FIR_TAGS: classDeclaration, funWithExtensionReceiver, functionDeclaration, functionalType, getter,
integerLiteral, lambdaLiteral, localProperty, nullableType, primaryConstructor, propertyDeclaration, propertyDelegate,
propertyWithExtensionReceiver, stringLiteral, typeParameter, typeWithExtension */
