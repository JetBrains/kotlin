// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-86149
// WITH_STDLIB

import lombok.Builder
import lombok.Singular
import lombok.experimental.SuperBuilder

// The builder fields of a `@SuperBuilder` class are its primary constructor parameters, exactly as for `@Builder`,
// so every check of `builderChecks_kotlin.kt` applies to them, in a root and in a subclass alike.

@SuperBuilder
open class WithPlainInitializer(
    val name: String = <!BUILDER_WILL_IGNORE_INITIALIZING_EXPRESSION!>"default"<!>,
)

@SuperBuilder
class ChildWithPlainInitializer(
    name: String,
    val other: Int = <!BUILDER_WILL_IGNORE_INITIALIZING_EXPRESSION!>1<!>,
) : WithPlainInitializer(name)

@SuperBuilder
open class WithMissingDefaultInitializer(
    <!BUILDER_DEFAULT_REQUIRES_INITIALIZING_EXPRESSION!>@Builder.Default<!>
    val name: String,
)

@SuperBuilder
class ChildWithMissingDefaultInitializer(
    name: String,
    <!BUILDER_DEFAULT_REQUIRES_INITIALIZING_EXPRESSION!>@Builder.Default<!>
    val other: Int,
) : WithMissingDefaultInitializer(name)

@SuperBuilder
open class Farm(
    <!CANNOT_SINGULARIZE_NAME!>@Singular<!>
    val sheep: List<String>,
)

@SuperBuilder
class ChildFarm(
    sheep: List<String>,
    <!CANNOT_SINGULARIZE_NAME!>@Singular<!>
    val fish: List<String>,
) : Farm(sheep)

@SuperBuilder
abstract class Container(
    <!UNSUPPORTED_SINGULAR_TYPE!>@Singular("thing")<!>
    val things: Array<String>,
)

@SuperBuilder
sealed class MixedDefaultAndSingular(
    <!BUILDER_DEFAULT_AND_SINGULAR_MIXED!>@Builder.Default<!>
    @Singular
    val items: List<String> = emptyList(),
)

// No diagnostics expected: builder-eligible properties used correctly, in both classes.
@SuperBuilder
open class CleanWidget(
    val id: Int,
    @Builder.Default
    val name: String = "default",
    @Singular
    val tags: List<String>,
)

@SuperBuilder
class CleanChildWidget(
    id: Int,
    name: String,
    tags: List<String>,
    @Builder.Default
    val size: Int = 1,
    @Singular
    val colors: Set<String>,
) : CleanWidget(id, name, tags)

// A property declared in the class body is not a builder field.
@SuperBuilder
open class BodyPropertiesAreNotBuilderFields(val id: Int, extra: String) {
    val <!BUILDER_PROPERTY_NOT_INCLUDED!>derived<!>: String = extra + id

    <!BUILDER_FIELD_ANNOTATION_ON_BODY_PROPERTY!>@Builder.Default<!>
    val <!BUILDER_PROPERTY_NOT_INCLUDED!>defaulted<!>: Int = 1

    <!BUILDER_FIELD_ANNOTATION_ON_BODY_PROPERTY, CANNOT_SINGULARIZE_NAME!>@Singular<!>
    val <!BUILDER_PROPERTY_NOT_INCLUDED!>sheep<!>: List<String> = emptyList()
}

@SuperBuilder
class ChildBodyProperties(id: Int, extra: String) : BodyPropertiesAreNotBuilderFields(id, extra) {
    val <!BUILDER_PROPERTY_NOT_INCLUDED!>childDerived<!>: String = extra

    <!BUILDER_FIELD_ANNOTATION_ON_BODY_PROPERTY!>@Builder.Default<!>
    val <!BUILDER_PROPERTY_NOT_INCLUDED!>childDefaulted<!>: Int = 2
}

// `toBuilder()` fills each builder field from the entity's property of that name. In a subclass, a property
// inherited from the parent is just as good as an own one, and a parameter without a property is as lost as in
// the parent.
@SuperBuilder(toBuilder = true)
open class ToBuilderParent(val kept: Int, <!TO_BUILDER_CANNOT_OBTAIN!>lost: Int<!>) {
    val <!BUILDER_PROPERTY_NOT_INCLUDED!>doubled<!>: Int = lost * 2
}

@SuperBuilder(toBuilder = true)
class ToBuilderChild(
    kept: Int,
    <!TO_BUILDER_CANNOT_OBTAIN!>lost: Int<!>,
    <!TO_BUILDER_CANNOT_OBTAIN!>alsoLost: String<!>,
) : ToBuilderParent(kept, lost + alsoLost.length)

@SuperBuilder(toBuilder = true)
open class ToBuilderOk(val a: Int)

@SuperBuilder(toBuilder = true)
class ToBuilderOkChild(a: Int, val b: Int) : ToBuilderOk(a)

fun test() {
    CleanChildWidget.builder().id(1).tag("t").color("c").build()
    ToBuilderOkChild.builder().a(1).b(2).build().toBuilder().a(3).build()
}

/* GENERATED_FIR_TAGS: additiveExpression, classDeclaration, functionDeclaration, integerLiteral,
multiplicativeExpression, primaryConstructor, propertyDeclaration, sealed, stringLiteral */
