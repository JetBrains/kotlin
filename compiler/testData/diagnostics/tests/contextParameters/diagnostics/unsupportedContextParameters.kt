// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB
// LANGUAGE: +ContextParameters +NameBasedDestructuring +DeprecateNameMismatchInShortDestructuringWithParentheses +EnableNameBasedDestructuringShortForm

<!SYNTAX!>context(_: String)<!>
class C {
    <!UNSUPPORTED!>context(_: String)<!>
    constructor() {}
}

class C2 {
    <!UNSUPPORTED!>context(_: String)<!>
    constructor() {}

    <!UNSUPPORTED!>context(_: String)<!>
    init {
    }
}

<!SYNTAX!>context(_: String)<!>
interface I

<!SYNTAX!>context(_: String)<!>
enum class E

<!SYNTAX!>context(_: String)<!>
annotation class A

<!SYNTAX!>context(_: String)<!>
object O

<!UNSUPPORTED!>context(_: String)<!>
typealias TA = Any

val objectExpression = context(<!UNRESOLVED_REFERENCE!>_<!><!SYNTAX!>: String<!>)<!SYNTAX!><!> object<!SYNTAX!><!> {}

<!UNSUPPORTED!>context(_: String)<!>
operator fun Any.getValue(thiz: Any?, metadata: Any?): Any = this

<!UNSUPPORTED!>context(_: String)<!>
operator fun Any.setValue(thiz: Any?, metadata: Any?, value: String): Any = this

<!UNSUPPORTED!>context(_: String)<!>
operator fun Any.provideDelegate(thiz: Any?, metadata: Any?): Any = this

var x: String = ""
    <!UNSUPPORTED!>context(_: String)<!> get
    <!UNSUPPORTED!>context(_: String)<!> set

var y: String = <!PROPERTY_INITIALIZER_NO_BACKING_FIELD!>""<!>
    <!UNSUPPORTED!>context(_: String)<!> get() = ""
    <!UNSUPPORTED!>context(_: String)<!> set(v) {}

<!UNSUPPORTED!>context(_: String)<!>
var Any.d <!DELEGATE_SPECIAL_FUNCTION_NONE_APPLICABLE!>by<!> ""

<!CONTEXT_PARAMETERS_WITH_BACKING_FIELD!>context<!>(_: String)
var b = ""

context(<!SYNTAX!><!>)
fun emptyContext() {}

<!SYNTAX!>context()<!>
class EmptyContextClass

context(<!CONTEXT_PARAMETER_WITHOUT_NAME!>String<!>)
fun contextReceiverSyntax() {}

@Target(AnnotationTarget.TYPE)
annotation class Anno

context(<!CONTEXT_PARAMETER_WITHOUT_NAME!>@Anno String<!>)
fun annotatedContextReceiverSyntax() {}

context(<!CONTEXT_PARAMETER_WITHOUT_NAME!>String<!>, _: Int)
fun mixedSyntax() {}

context(<!SYNTAX!><!>: String)
fun missingName() {}

<!SYNTAX!>context(String)<!>
class ClassWithContextReceiverSyntax {
    <!UNSUPPORTED!>context(<!CONTEXT_PARAMETER_WITHOUT_NAME!>String<!>)<!>
    constructor() {}
}

<!SYNTAX!>context(x: String = "")<!>
class ClassWithContextDefaultValue

context(<!CONTEXT_PARAMETER_WITH_DEFAULT!>x: String = ""<!>)
val contextHasDefaultValue: String get() = ""

context(<!CONTEXT_PARAMETER_WITH_DEFAULT!>x: String = ""<!>)
fun contextHasDefaultValue() {}

context(<!WRONG_MODIFIER_TARGET!>vararg<!> x: String, <!VAL_OR_VAR_ON_FUN_PARAMETER!>var<!> y: String, <!VAL_OR_VAR_ON_FUN_PARAMETER!>val<!> z: String, <!CONTEXT_PARAMETER_MUST_BE_NOINLINE!>crossinline f1: () -> Unit<!>, noinline f2: () -> Unit)
inline fun contextHasModifier() {}

fun test(collection : Array<Pair<Int,Int>>) {
    <!UNSUPPORTED!>context(s: String)<!>
    val x = 1

    <!UNSUPPORTED!>context(s: String)<!> val y = 1

    when (<!UNSUPPORTED!>context(s: String)<!> val z = 1) {
        else -> {}
    }

    for (<!UNSUPPORTED!>context(a: String)<!> item: Int in 1..10) { }

    for (<!UNSUPPORTED!>context(a: String)<!> (<!UNRESOLVED_REFERENCE!>b<!>, <!UNRESOLVED_REFERENCE!>c<!>) in collection) { }
    for (<!UNSUPPORTED!>context(a: String)<!> [b, c] in collection) { }

    <!UNSUPPORTED!>context(a: String)<!>
    val (<!NAME_BASED_DESTRUCTURING_UNDERSCORE_WITHOUT_RENAMING!>_<!>, <!UNRESOLVED_REFERENCE!>b<!>) = Pair(1, 2)

    <!UNSUPPORTED!>context(a: String)<!>
    val [_, b2] = Pair(1, 2)

    fun local(<!UNSUPPORTED!>context(a: A)<!> f: Int = 1) { }
}

class PropertyInConstructor(<!UNSUPPORTED!>context(a: String)<!> val k: Boolean = true)

fun runWithA(block: context(String) () -> Unit) {
}

fun localFunctionsContextParametersWithoutType() {
    val t2 = context(<!UNRESOLVED_REFERENCE!>a<!>)<!SYNTAX!><!> fun () { }
    runWithA(context(<!UNRESOLVED_REFERENCE!>a<!>)<!SYNTAX!><!> <!TOO_MANY_ARGUMENTS!>fun () { }<!>)

    context(<!UNRESOLVED_REFERENCE!>a<!>)
    fun contextReceiverSyntax() {}
}

fun localFunctionsContextParametersDisambiguation(a: Int) {
    // `context` is a call with missing lambda argument (that's why inapplicable)
    // `localFun` is a declaration that's not related to the context call
    <!NONE_APPLICABLE!>context<!>(a)
    fun localFun() {}
}

var withSetterParameter: String = ""
    set(<!UNSUPPORTED!>context(a: String)<!> value) {}

val withBackingField: String
    <!UNSUPPORTED!>context(a: String)<!> <!REDUNDANT_EXPLICIT_BACKING_FIELD!>field<!> = ""
    <!PROPERTY_WITH_EXPLICIT_FIELD_AND_ACCESSORS!>get()<!> = field

fun <<!UNSUPPORTED!>context(a: String)<!> T> typeParameter() {}

enum class EnumWithEntry {
    <!UNSUPPORTED!>context(a: String)<!> ENTRY
}

context(a: String)
val <!NON_LOCAL_DESTRUCTURING_DECLARATION!>(<!UNRESOLVED_REFERENCE!>topLevelDestructuring1<!>, <!UNRESOLVED_REFERENCE!>topLevelDestructuring2<!>)<!> = Pair(1, 2)

fun otherLocalPositions() {
    try {
    } catch (<!UNSUPPORTED!>context(a: String)<!> e: Exception) {
    }

    val anonymous = fun(<!UNSUPPORTED!>context(a: String)<!> p: Int) {}
}

class WithNestedTypeAlias {
    <!UNSUPPORTED!>context(_: String)<!>
    typealias Nested = Any
}

/* GENERATED_FIR_TAGS: annotationDeclaration, anonymousFunction, classDeclaration, crossinline, destructuringDeclaration,
enumDeclaration, enumEntry, explicitBackingField, forLoop, funWithExtensionReceiver, functionDeclaration,
functionDeclarationWithContext, functionalType, getter, init, integerLiteral, interfaceDeclaration, localFunction,
localProperty, noinline, nullableType, objectDeclaration, primaryConstructor, propertyDeclaration,
propertyDeclarationWithContext, propertyDelegate, propertyWithExtensionReceiver, rangeExpression, secondaryConstructor,
setter, stringLiteral, thisExpression, tryExpression, typeAliasDeclaration, typeParameter, typeWithContext,
unnamedLocalVariable, vararg, whenExpression, whenWithSubject */
