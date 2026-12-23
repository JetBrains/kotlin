// RUN_PIPELINE_TILL: CODEGEN
// ISSUE: KT-91817
// WITH_STDLIB
// FULL_JDK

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
    @field:Anno("") a: Int,
    @get:Anno("") b: Int,
    @set:Anno("") c: Int,
    @setparam:Anno("") d: Int,
    @property:Anno("") e: Int,
    @delegate:Anno("") f: Int,
    @field:[Anno("") Anno2] g: Int,
)

class Arguments(
    @field:Anno(unresolved) a: Int,
    @field:Unresolved b: Int,
    @field:Anno(1) c: Int,
    @field:Anno() d: Int,
    @field:Anno(run { "" }) e: Int,
    @field:Anno("", "") f: Int,
)

class AnnotationClasses(
    @field:DeprecatedAnno a: Int,
    @field:Host.PrivateAnno b: Int,
    @field:ExperimentalAnno c: Int,
    @field:Marker d: Int,
    @get:Marker e: Int,
)

class Repeated(
    @field:Anno2 @field:Anno2 a: Int,
    @Anno2 @field:Anno2 b: Int,
    @field:RepeatableAnno @field:RepeatableAnno c: Int,
    @RepeatableAnno @field:RepeatableAnno d: Int,
    @field:AnnoWithContainer @field:AnnoWithContainer @field:AnnoContainer([]) e: Int,
)

class StandardAnnotations(
    @field:Volatile a: Int,
    @get:JvmName("x") b: Int,
    @property:Deprecated("", level = DeprecationLevel.HIDDEN) c: Int,
    @field:Suppress("UNRESOLVED_REFERENCE") d: Int,
    @get:JvmSynthetic e: Int,
    @field:JvmField f: Int,
    @property:DeprecatedSinceKotlin(warningSince = "1.0") g: Int,
) {
    val usage = c
}

enum class E(@field:Anno("") a: Int) {
    X(1)
}

fun local() {
    class L(@field:Anno("") a: Int)
}

class Outer {
    inner class I(@field:Anno("") a: Int)
}

class PrivateConstructor private constructor(@field:Anno("") a: Int)

class Parameters(
    @field:Anno("") vararg a: Int,
    @field:Anno("") b: Int = 1,
    @field:Anno("") c: Int = run { val x = 1; x },
    @field:Anno("") d: Int,
) {
    val d = d
}

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, enumDeclaration, enumEntry, functionDeclaration,
integerLiteral, lambdaLiteral, localClass, localProperty, nestedClass, primaryConstructor, propertyDeclaration,
stringLiteral, vararg */
