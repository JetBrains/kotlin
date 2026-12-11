// RUN_PIPELINE_TILL: CODEGEN

fun redundantNullable(
    space: Int? <!REDUNDANT_NULLABLE!>?<!>,
    comment: Int? /* c */ <!REDUNDANT_NULLABLE!>?<!>,
    spaceAndComment: Int? /* c */ <!REDUNDANT_NULLABLE!>??<!>,
) {
}

/* GENERATED_FIR_TAGS: functionDeclaration, nullableType */
