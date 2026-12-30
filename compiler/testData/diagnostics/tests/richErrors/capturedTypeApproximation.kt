// RUN_PIPELINE_TILL: CODEGEN
// ISSUE: KT-93091
// FIR_DUMP

error object MyError

interface B<E : RichError> {
    fun foo(): Int | E
    fun nullable(): Int? | E
    fun list(): List<Int | E>
    fun mutableList(): MutableList<Int | E>
    fun function(): (Int | E) -> Int | E
}

interface C<T> {
    fun foo(): T | MyError
}

interface Inv<T>

interface Rec<T : Inv<T | MyError>> {
    fun foo(): T
}

fun star(x: B<*>) = x.foo()
fun out(x: B<out MyError>) = x.foo()
fun `in`(x: B<in MyError>) = x.foo()
fun nullable(x: B<*>) = x.nullable()
fun list(x: B<*>) = x.list()
fun mutableList(x: B<*>) = x.mutableList()
fun function(x: B<*>) = x.function()
fun nonErrorComponent(x: C<*>) = x.foo()
fun recursive(x: Rec<*>) = x.foo()
val B<*>.property get() = foo()

class Member(val x: B<*>) {
    val property = x.foo()
    fun function() = x.foo()
}

/* GENERATED_FIR_TAGS: capturedType, classDeclaration, functionDeclaration, functionalType, getter, inProjection,
interfaceDeclaration, nullableType, objectDeclaration, outProjection, primaryConstructor, propertyDeclaration,
propertyWithExtensionReceiver, starProjection, typeConstraint, typeParameter */
