// RUN_PIPELINE_TILL: CODEGEN
// FIR_DUMP

error object E1
error object E2

fun <T> select(a: T, b: T): T = a

fun <F : RichError> test(nullableE1: E1?, s: String, nullableUnion: E1? | E2, nullableF: F?) {
    select(nullableE1, s)
    select(nullableE1, E2)
    select(nullableUnion, s)
    select(nullableUnion, nullableE1)
    select(nullableF, s)
    select(nullableF, E2)
    val x = if (s.length > 0) nullableE1 else s
    val y = if (s.length > 0) nullableUnion else nullableF
}

/* GENERATED_FIR_TAGS: comparisonExpression, functionDeclaration, ifExpression, integerLiteral, localProperty,
nullableType, objectDeclaration, propertyDeclaration, typeConstraint, typeParameter */
