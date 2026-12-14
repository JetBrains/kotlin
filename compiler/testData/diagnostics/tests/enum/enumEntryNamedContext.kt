// RUN_PIPELINE_TILL: CODEGEN
// ISSUE: KT-90777

annotation class Ann

enum class E1(val code: String) {
    context("context"),
    ;
}

enum class E2(val code: String) {
    first("first"),
    context("context") {},
    last("last"),
    ;
}

enum class E3(val code: String) {
    @Ann context("context"),
}

enum class E4(val code: String) {
    context("context");

    fun foo() {}
}

fun test() {
    E1.context.code
    E2.context.code
    E3.context.code
    E4.context.code
}

/* GENERATED_FIR_TAGS: annotationDeclaration, enumDeclaration, enumEntry, functionDeclaration, primaryConstructor,
propertyDeclaration */
