// COMPILATION_ERRORS

fun unclosedList(context(a: A p: Int) {}

fun emptyList(context() p: Int) {}

fun nestedInDefaultValue(context(a: A = { fun f(context(b: B) q: Int) {} }) p: Int) {}

fun nestedInModifierList(context(context(a: A) q: Int) p: Int) {}

// Declarations in an annotation argument of another declaration, whose modifier list is parsed twice
@Ann({ context(b: B) typealias Inner = Int }) context(a: A) typealias AnnotationWithLambda = Int

context(a: A) @Ann({ context(b: B) val (x, y) = p }) val (c, d) = p

context(a: A) val <T : @Ann({ context(b: B) val <U> (x, y) = p }) Any> (c, d) = p

// The modifier lists of these declarations are parsed as a property accessor or an enum entry first
val property = 1
context(a: A) fun afterProperty() {}

val propertyBeforeTypeAlias = 1
context(a: A) typealias AfterProperty = Int

enum class E {
    context(a: A) fun foo() {}
}

enum class E2 {
    context(a: A) typealias T = Int
}

// Not destructuring declarations: a receiver type in parentheses
context(a: A) val (A?).nullableReceiver: Int get() = 1

context(a: A) val (() -> Unit).functionalReceiver: Int get() = 1

context(a: A) val <T : @Ann(object { context(b: B) val <U> U.inner: Int get() = 1 }) Any> T.withTypeParameters: Int get() = 1

// A receiver type before the entries of a destructuring declaration
context(a: A) val String.(c, d) = p

// Not a destructuring declaration: the receiver recovery takes the brackets
context(a: A) val [bad].p = 0

// An initializer and a secondary constructor aren't declarations at the top level
context(a: A) init {}

context(a: A) constructor()

// A token remapped in the first parse of a context parameter list changes how a later parse of it recovers
context(c: C = @A val <T dynamic . . (x, y) = pair) class Inner

context(o: O) @Outer(object { context(c: C = @A val <T dynamic . . (x, y) = pair) class Inner }) class Outer

// Unclosed context parameter lists nested in default values
context(c: C = object { context(c: C = object { context(c: C = object { class C0 } class C1 } class C2 } class C3
