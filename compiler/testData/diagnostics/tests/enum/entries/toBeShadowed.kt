// RUN_PIPELINE_TILL: CODEGEN
// LANGUAGE: -PrioritizedEnumEntries -CompanionBlocks
// WITH_STDLIB
// ISSUE: KT-56587

enum class E05 {
    ;
    object <!REDECLARATION_DEPRECATION_WARNING!>entries<!>
}

fun test05() {
    println(<!DEPRECATED_ACCESS_TO_ENTRIES_AS_QUALIFIER!>E05.entries<!>)
}

enum class E07(val entries: String) {
    ;
    fun test() {
        println(entries)
    }
}

enum class E071 {
    ;
    constructor(entries: String) {
        println(entries)
    }
}

enum class E09 {
    ;
    val entries: String = "entries"
    fun test() {
        println(entries)
    }
}

interface I01 {
    val entries: String
        get() = "entries"
}

enum class E10 : I01 {
    ;
    fun test() {
        println(entries)
    }
}

/* GENERATED_FIR_TAGS: enumDeclaration, functionDeclaration, getter, interfaceDeclaration, nestedClass,
objectDeclaration, primaryConstructor, propertyDeclaration, secondaryConstructor, stringLiteral */
