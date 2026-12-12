// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-86149
// WITH_STDLIB
// FULL_JDK

// FILE: test.kt

import lombok.Singular
import lombok.experimental.SuperBuilder

// `lombok.singular.useGuava=true` builds every `@Singular` collection with Guava, which is not on the classpath here.
@SuperBuilder
open class UseGuavaWithoutGuava(
    <!SINGULAR_REQUIRES_GUAVA!>@Singular("word")<!> val words: List<String>,
    <!SINGULAR_REQUIRES_GUAVA!>@Singular("mapping")<!> val mappings: Map<String, Int>,
    val plain: List<String>,
)

@SuperBuilder
class ChildUseGuavaWithoutGuava(
    words: List<String>,
    mappings: Map<String, Int>,
    plain: List<String>,
    <!SINGULAR_REQUIRES_GUAVA!>@Singular("tag")<!> val tags: Set<String>,
) : UseGuavaWithoutGuava(words, mappings, plain)

// FILE: lombok.config
lombok.singular.useGuava=true

/* GENERATED_FIR_TAGS: classDeclaration, primaryConstructor, propertyDeclaration */
