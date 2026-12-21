// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-93039
// LANGUAGE: +AnnotationAllUseSiteTarget

annotation class Ann<T>

@Target(AnnotationTarget.TYPE)
annotation class Tag(val n: Int)

@Ann<@Tag(1) String>
class A(
    @all:Ann<@Tag(2) String> val x: String,
    @Ann<List<@Tag(3) String>> y: String,
    @all:[<!INAPPLICABLE_ALL_TARGET_IN_MULTI_ANNOTATION!>Ann<@Tag(4) String><!>] val z: String,
)

@Ann<@Tag(5) String>
fun f() {}

fun <T> g() where <!ANNOTATION_IN_WHERE_CLAUSE_ERROR!>@Ann<@Tag(6) String><!> T : Any {}

/* GENERATED_FIR_TAGS: annotationDeclaration, annotationUseSiteTargetAll, classDeclaration, functionDeclaration,
integerLiteral, nullableType, primaryConstructor, propertyDeclaration, typeConstraint, typeParameter */
