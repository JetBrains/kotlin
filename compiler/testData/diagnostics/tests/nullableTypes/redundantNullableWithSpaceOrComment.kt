// RUN_PIPELINE_TILL: CODEGEN
// COMPARE_PARSE_TREES

// The parse trees mark the redundant `?` differently when a space or a comment precedes it

fun redundantNullable(
    space: Int?<!REDUNDANT_NULLABLE{PSI;LT}!> <!><!REDUNDANT_NULLABLE{PSI;KMP}!>?<!>,
    comment: Int?<!REDUNDANT_NULLABLE{PSI;LT}!> <!><!REDUNDANT_NULLABLE{PSI;KMP}!>/* c */<!> ?,
    spaceAndComment: Int?<!REDUNDANT_NULLABLE{PSI;LT}!> <!REDUNDANT_NULLABLE{PSI;KMP}!>/* c */ ??<!><!>,
) {
}

/* GENERATED_FIR_TAGS: functionDeclaration, nullableType */
