// COMPILATION_ERRORS

context(a: A = { context(b: B) class Local }) class NestedInDefaultValue

context(context(a: A) class) class NestedInModifierList

context(a: A?.() -> Unit, b: B = c ?: d!!) class JoinedTokens

// Classes in an annotation argument of another class, whose modifier list is parsed twice
@Ann(@Ann context(b: B) class NestedBeforeList) context(a: A) class AnnotationBeforeList

context(a: A) @Ann(@Ann context(b: B) class NestedAfterList) class AnnotationAfterList

context(a: A) @Ann({ context(b: B) class LocalInLambda }) class AnnotationWithLambda

@Ann(object { context(a: A) enum NestedEnumWithoutClassKeyword }) context(b: B) class AnnotationWithObject

@Ann(object : I by f(@Ann context(a: A) class NestedInDelegate) {}) context(b: B) class AnnotationWithDelegation

fun valueParameter(context(a: A) class) {}

class TypeParameter<context(a: A) class T>

fun local() {
    enum context(a: A) LocalEnumWithoutClassKeyword
}

// The second parse of these modifier lists has a context parameter list where the first one had none: the first one remaps `get`
@Ann<@get context(A) T> private context(b: B) class RemappedTokenBeforeList {}

context(a: A) @Ann<@get context(B) class RemappedTokenAfterList {}

// The parses of the nested modifier list alternate between two ways to parse `@get`
@Ann(@Ann context(a: A) @Ann<@get> class RemappedTokenInNestedClass) context(b: B) class RemappedTokenInAnnotationArgument

// Not enum classes: `context` and `value` aren't identifiers in the position of the class name
context(a: A) enum context {}

enum context(a: A) value
