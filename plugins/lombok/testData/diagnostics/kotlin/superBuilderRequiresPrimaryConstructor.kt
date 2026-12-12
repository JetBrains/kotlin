// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-86149

import lombok.experimental.SuperBuilder

// A class-level builder builds out of the primary constructor and nothing else, so a class that declares none
// leaves `build()` with nothing to call. Unlike with `@Builder`, there is no constructor-level alternative:
// `@SuperBuilder` is `@Target(TYPE)`.
<!BUILDER_REQUIRES_PRIMARY_CONSTRUCTOR!>@SuperBuilder<!>
open class NoPrimaryConstructorRoot {
    val x: Int

    constructor(x: Int) {
        this.x = x
    }
}

@SuperBuilder
open class Root(val x: Int)

<!BUILDER_REQUIRES_PRIMARY_CONSTRUCTOR!>@SuperBuilder<!>
class NoPrimaryConstructorChild : Root {
    val y: Int

    constructor(x: Int, y: Int) : super(x) {
        this.y = y
    }
}

// An abstract class is never instantiated by its builder, but its subclasses still delegate to its primary
// constructor through the builder fields, so it needs one too.
<!BUILDER_REQUIRES_PRIMARY_CONSTRUCTOR!>@SuperBuilder<!>
abstract class NoPrimaryConstructorAbstract {
    constructor(x: Int)
}

fun test() {
    NoPrimaryConstructorRoot.<!UNRESOLVED_REFERENCE!>builder<!>()
    NoPrimaryConstructorChild.<!UNRESOLVED_REFERENCE!>builder<!>()
    Root.builder().x(1).build()
}

/* GENERATED_FIR_TAGS: assignment, classDeclaration, functionDeclaration, integerLiteral, primaryConstructor,
propertyDeclaration, secondaryConstructor, thisExpression */
