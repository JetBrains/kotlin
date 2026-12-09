// LL_FIR_DIVERGENCE
// The LL tests run on PSI, which marks the redundant `?` itself, while LightTree marks the space before it and KMP marks
// the comment before it. The compiler tests that write the `.kt` file don't run on PSI, so the PSI ranges are kept here
// LL_FIR_DIVERGENCE
// RUN_PIPELINE_TILL: CODEGEN
// COMPARE_PARSE_TREES

// The parse trees mark the redundant `?` differently when a space or a comment precedes it

fun redundantNullable(
    space: Int?<!REDUNDANT_NULLABLE{LT}!> <!><!REDUNDANT_NULLABLE{PSI;KMP}!>?<!>,
    comment: Int?<!REDUNDANT_NULLABLE{LT}!> <!><!REDUNDANT_NULLABLE{KMP}!>/* c */<!> <!REDUNDANT_NULLABLE!>?<!>,
    spaceAndComment: Int?<!REDUNDANT_NULLABLE{LT}!> <!REDUNDANT_NULLABLE{KMP}!>/* c */ <!REDUNDANT_NULLABLE!>??<!><!><!>,
) {
}

/* GENERATED_FIR_TAGS: functionDeclaration, nullableType */
