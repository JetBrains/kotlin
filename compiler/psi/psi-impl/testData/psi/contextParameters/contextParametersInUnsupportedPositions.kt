// COMPILATION_ERRORS

context(a: A) package test

annotation class Anno

context(a: A)
typealias TopLevelTypeAlias = String

@Anno context(a: A) private typealias AnnotatedTypeAlias = String

context(a: A) context(b: B) typealias TwoLists = String

context(a: A)
val (x1, y1) = p

context(a: A)
val [x2, y2] = p

context(a: A)
var (val x3, var y3) = p

context(a: A)
val <T> (x4, y4) = p

var accessors: String
    context(a: A) get() = ""
    @Anno context(a: A) private set(value) {}

val withBackingField: String
    context(a: A) field = ""
    get() = field

var setterParameter: String = ""
    set(context(a: A) value) {}

fun valueParameters(context(a: A) p: Int, @Anno context(b: B) vararg q: Int, context(c: C)) {}

fun <context(a: A) T> typeParameterOfFunction() {}

class TypeParameterOfClass<@Anno context(a: A) T>

class ConstructorParameters(context(a: A) val p: Int, context(b: B) q: Int)

enum class Enum {
    context(a: A) ENTRY,
    @Anno context(a: A) ENTRY_WITH_BODY {
    },
    ;
}

class Members {
    context(a: A)
    init {}

    context(a: A)
    typealias NestedTypeAlias = String

    context(a: A)
    constructor()

    context(a: A)
    private constructor(p: Int) : this()
}

class PrimaryConstructor context(a: A) constructor()

class PrimaryConstructorWithModifiers @Anno context(a: A) private constructor(p: Int)

fun local() {
    context(a: A)
    typealias LocalTypeAlias = String

    context(a: A)
    val (x1, y1) = p

    context(a: A)
    val [x2, y2] = p

    val (context(a: A) x3, y3) = p

    when (context(a: A) val subject = 1) {
        else -> {}
    }

    for (context(a: A) item in items) {}

    for (context(a: A) (x4, y4) in items) {}

    for ((context(a: A) x5, y5) in items) {}

    try {
    } catch (context(a: A) e: Exception) {
    }

    fun localFunction(context(a: A) p: Int) {}

    val anonymousFunction = fun(context(a: A) p: Int) {}
}

// Valid positions

context(a: A)
fun function(p: Int) {}

context(a: A)
val property: Int get() = 1

context(a: A)
val (A).propertyWithReceiverInParentheses: Int get() = 1

context(a: A)
val <T> T.propertyWithTypeParameter: Int get() = 1

fun localValid() {
    context(a: A)
    fun localFunction() {}

    context(a: A)
    val localProperty = 1
}
