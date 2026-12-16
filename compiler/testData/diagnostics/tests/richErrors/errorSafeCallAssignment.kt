// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92510
error class NotFound

class User(var name: String, var age: Int) {
    val id = 1
}

fun find(): User | NotFound = NotFound()

class Box(var user: User)

fun findBox(): Box | NotFound = NotFound()

var User.nick: String
    get() = name
    set(v) { name = v }

fun simple() {
    find()|.name = ""
    find()|.name += ""
    find()|.age++
}

fun variable(r: User | NotFound) {
    r|.name = ""
}

fun <T : User | NotFound> typeParameter(r: T) {
    r<!UNSAFE_CALL!>|.<!>name = "" // TODO(KT-89099)
}

fun chained() {
    findBox()|.user = User("", 0)
    findBox()|.user|.name = ""
}

fun extensionProperty() {
    find()|.nick = ""
}

fun valProperty() {
    find()|.<!VAL_REASSIGNMENT!>id<!> = 2
    find()|.<!VAL_REASSIGNMENT!>id<!> += 2
}

fun nonUnionReceiver(u: User) {
    u<!UNNECESSARY_SAFE_CALL!>|.<!>name = ""
}

fun parenthesized() {
    <!WRAPPED_LHS_IN_ASSIGNMENT_WARNING!>(find()|.<!VARIABLE_EXPECTED!>name<!>)<!> = ""
}

fun inLambda() = run { find()|.name = "" }

fun nullableSafeCall(u: User?) {
    u?.name = ""
    u?.<!VAL_REASSIGNMENT!>id<!> = 2
}

/* GENERATED_FIR_TAGS: additiveExpression, assignment, classDeclaration, functionDeclaration, getter,
incrementDecrementExpression, integerLiteral, lambdaLiteral, localProperty, nullableType, primaryConstructor,
propertyDeclaration, propertyWithExtensionReceiver, safeCall, setter, stringLiteral, typeConstraint, typeParameter */
