// RUN_PIPELINE_TILL: CODEGEN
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
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Anno("")<!> a: Int,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@get:Anno("")<!> b: Int,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@set:Anno("")<!> c: Int,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@setparam:Anno("")<!> d: Int,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@property:Anno("")<!> e: Int,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@delegate:Anno("")<!> f: Int,
    @field:[<!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>Anno("")<!> <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>Anno2<!>] g: Int,
)

class Arguments(
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Anno(unresolved)<!> a: Int,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Unresolved<!> b: Int,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Anno(1)<!> c: Int,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Anno()<!> d: Int,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Anno(run { "" })<!> e: Int,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Anno("", "")<!> f: Int,
)

class AnnotationClasses(
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:DeprecatedAnno<!> a: Int,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Host.PrivateAnno<!> b: Int,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:ExperimentalAnno<!> c: Int,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Marker<!> d: Int,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@get:Marker<!> e: Int,
)

class Repeated(
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Anno2<!> <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Anno2<!> a: Int,
    @Anno2 <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Anno2<!> b: Int,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:RepeatableAnno<!> <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:RepeatableAnno<!> c: Int,
    @RepeatableAnno <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:RepeatableAnno<!> d: Int,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:AnnoWithContainer<!> <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:AnnoWithContainer<!> <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:AnnoContainer([])<!> e: Int,
)

class StandardAnnotations(
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Volatile<!> a: Int,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@get:JvmName("x")<!> b: Int,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@property:Deprecated("", level = DeprecationLevel.HIDDEN)<!> c: Int,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Suppress("UNRESOLVED_REFERENCE")<!> d: Int,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@get:JvmSynthetic<!> e: Int,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:JvmField<!> f: Int,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@property:DeprecatedSinceKotlin(warningSince = "1.0")<!> g: Int,
) {
    val usage = c
}

enum class E(<!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Anno("")<!> a: Int) {
    X(1)
}

fun local() {
    class L(<!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Anno("")<!> a: Int)
}

class Outer {
    inner class I(<!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Anno("")<!> a: Int)
}

class PrivateConstructor private constructor(<!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Anno("")<!> a: Int)

class Parameters(
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Anno("")<!> vararg a: Int,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Anno("")<!> b: Int = 1,
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Anno("")<!> c: Int = run { val x = 1; x },
    <!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Anno("")<!> d: Int,
) {
    val d = d
}

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, enumDeclaration, enumEntry, functionDeclaration,
integerLiteral, lambdaLiteral, localClass, localProperty, nestedClass, primaryConstructor, propertyDeclaration,
stringLiteral, vararg */
