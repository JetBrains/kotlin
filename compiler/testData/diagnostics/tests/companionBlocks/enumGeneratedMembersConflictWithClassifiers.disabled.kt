// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB
// LANGUAGE_FEATURE_TOGGLED: CompanionBlocks
// ISSUE: KT-90179

enum class NestedClass {
    A;

    class <!REDECLARATION_DEPRECATION_WARNING!>entries<!>
}

enum class NestedInterface {
    A;

    interface <!REDECLARATION_DEPRECATION_WARNING!>entries<!>
}

enum class NestedObject {
    A;

    object <!REDECLARATION_DEPRECATION_WARNING!>entries<!>
}

enum class NamedCompanionObject {
    A;

    companion object <!REDECLARATION_DEPRECATION_WARNING!>entries<!>
}

enum class NestedTypeAlias {
    A;

    typealias <!REDECLARATION_DEPRECATION_WARNING!>entries<!> = String
}

enum class OtherGeneratedMembers {
    A;

    class values
    object valueOf
}

enum class EnumEntry {
    <!DECLARATION_OF_ENUM_ENTRY_ENTRIES_ERROR!>entries<!>
}

class NotAnEnum {
    class entries
}

/* GENERATED_FIR_TAGS: classDeclaration, enumDeclaration, enumEntry, interfaceDeclaration, nestedClass,
objectDeclaration, typeAliasDeclaration */
