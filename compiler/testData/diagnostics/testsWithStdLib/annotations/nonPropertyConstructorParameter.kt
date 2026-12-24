// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-91817
// WITH_STDLIB
// FULL_JDK
// LANGUAGE_FEATURE_TOGGLED: ReportPropertyAnnotationsOnNonPropertyParameters

annotation class Anno(val s: String)
annotation class Anno2

@Repeatable
annotation class RepeatableAnno

@JvmRepeatable(AnnoContainer::class)
annotation class AnnoWithContainer
annotation class AnnoContainer(val value: Array<AnnoWithContainer>)

@Deprecated("", level = DeprecationLevel.ERROR)
annotation class DeprecatedAnno

@RequiresOptIn
annotation class Marker

@Marker
annotation class ExperimentalAnno

class Host {
    private annotation class PrivateAnno
}

class Targets(
    <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:Anno("")<!> a: Int,
    <!INAPPLICABLE_TARGET_ON_PROPERTY, WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@get:Anno("")<!> b: Int,
    <!INAPPLICABLE_TARGET_ON_PROPERTY, WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@set:Anno("")<!> c: Int,
    <!INAPPLICABLE_TARGET_ON_PROPERTY!>@setparam:Anno("")<!> d: Int,
    <!INAPPLICABLE_TARGET_ON_PROPERTY, WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@property:Anno("")<!> e: Int,
    <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@delegate:Anno("")<!> f: Int,
    @field:[<!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>Anno("")<!> <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>Anno2<!>] g: Int,
)

class Arguments(
    <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:Anno(<!UNRESOLVED_REFERENCE!>unresolved<!>)<!> a: Int,
    @field:<!UNRESOLVED_REFERENCE!>Unresolved<!> b: Int,
    <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:Anno(<!ARGUMENT_TYPE_MISMATCH!>1<!>)<!> c: Int,
    <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:<!NO_VALUE_FOR_PARAMETER!>Anno<!>()<!> d: Int,
    <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:Anno(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>run { "" }<!>)<!> e: Int,
    <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:Anno("", <!TOO_MANY_ARGUMENTS!>""<!>)<!> f: Int,
)

class AnnotationClasses(
    <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:<!DEPRECATION_ERROR!>DeprecatedAnno<!><!> a: Int,
    <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:Host.<!INVISIBLE_REFERENCE, INVISIBLE_REFERENCE!>PrivateAnno<!><!> b: Int,
    <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:<!OPT_IN_USAGE_ERROR!>ExperimentalAnno<!><!> c: Int,
    <!OPT_IN_MARKER_ON_WRONG_TARGET, WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:Marker<!> d: Int,
    <!INAPPLICABLE_TARGET_ON_PROPERTY, OPT_IN_MARKER_ON_WRONG_TARGET, WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@get:Marker<!> e: Int,
)

class Repeated(
    <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:Anno2<!> <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:Anno2<!> a: Int,
    @Anno2 <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:Anno2<!> b: Int,
    <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:RepeatableAnno<!> <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:RepeatableAnno<!> c: Int,
    @RepeatableAnno <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:RepeatableAnno<!> d: Int,
    <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:AnnoWithContainer<!> <!REPEATED_ANNOTATION_WITH_CONTAINER, WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:AnnoWithContainer<!> <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:AnnoContainer([])<!> e: Int,
)

class StandardAnnotations(
    <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:Volatile<!> a: Int,
    <!INAPPLICABLE_TARGET_ON_PROPERTY, WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@get:JvmName("x")<!> b: Int,
    <!INAPPLICABLE_TARGET_ON_PROPERTY, WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@property:Deprecated("", level = DeprecationLevel.HIDDEN)<!> c: Int,
    <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:Suppress(<!ERROR_SUPPRESSION!>"UNRESOLVED_REFERENCE"<!>)<!> d: Int,
    <!INAPPLICABLE_TARGET_ON_PROPERTY, WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@get:JvmSynthetic<!> e: Int,
    <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:JvmField<!> f: Int,
    <!INAPPLICABLE_TARGET_ON_PROPERTY, WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@property:<!DEPRECATED_SINCE_KOTLIN_OUTSIDE_KOTLIN_SUBPACKAGE, DEPRECATED_SINCE_KOTLIN_WITHOUT_DEPRECATED!>DeprecatedSinceKotlin<!>(warningSince = "1.0")<!> g: Int,
) {
    val usage = c
}

enum class E(<!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:Anno("")<!> a: Int) {
    X(1)
}

fun local() {
    class L(<!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:Anno("")<!> a: Int)
}

class Outer {
    inner class I(<!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:Anno("")<!> a: Int)
}

class PrivateConstructor private constructor(<!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:Anno("")<!> a: Int)

class Parameters(
    <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:Anno("")<!> vararg a: Int,
    <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:Anno("")<!> b: Int = 1,
    @field:Anno("") c: Int = run { val x = 1; x },
    <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:Anno("")<!> d: Int,
) {
    val d = d
}

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, enumDeclaration, enumEntry, functionDeclaration,
integerLiteral, lambdaLiteral, localClass, localProperty, nestedClass, primaryConstructor, propertyDeclaration,
stringLiteral, vararg */
