// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-86149
// WITH_STDLIB

import lombok.experimental.SuperBuilder

// `@SuperBuilder` needs a constructor to call and a companion object to host `builder()`, so, like `@Builder`,
// it does nothing on these targets. Lombok reports "@SuperBuilder is only supported on classes." for them.
<!ANNOTATION_HAS_NO_EFFECT!>@SuperBuilder<!>
interface SuperBuilderInterface

<!ANNOTATION_HAS_NO_EFFECT!>@SuperBuilder<!>
annotation class SuperBuilderAnnotationClass

<!ANNOTATION_HAS_NO_EFFECT!>@SuperBuilder<!>
enum class SuperBuilderEnum(val id: Int) { A(1) }

<!ANNOTATION_HAS_NO_EFFECT!>@SuperBuilder<!>
object SuperBuilderObject

<!ANNOTATION_HAS_NO_EFFECT!>@lombok.SuperBuilder<!>
object SuperBuilderObjectFromMainPackage

// An inner class's constructor takes the outer instance, which a builder doesn't hold; and a static `builder()`
// is impossible in an inner class anyway. Lombok refuses it too.
class Outer {
    <!ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS!>@SuperBuilder<!>
    inner class SuperBuilderInner(val value: Int)

    @SuperBuilder
    open class SuperBuilderNested(val value: Int)

    // A nested child of an inner parent: the parent has no builder to extend.
    <!ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS!>@SuperBuilder<!>
    inner class SuperBuilderInnerChild(value: Int) : SuperBuilderNested(value)
}

// Unlike `@Builder`, `@SuperBuilder` is fine on abstract and sealed classes: they get an abstract builder for
// their subclasses to extend, but no `builder()` of their own, since there is nothing to instantiate.
@SuperBuilder
abstract class SuperBuilderAbstract(val id: Int)

@SuperBuilder
sealed class SuperBuilderSealed(val id: Int)

@SuperBuilder
class SuperBuilderSealedImpl(id: Int) : SuperBuilderSealed(id)

@SuperBuilder
open class SuperBuilderOpen(val id: Int)

fun test() {
    SuperBuilderInterface.<!UNRESOLVED_REFERENCE!>builder<!>()
    SuperBuilderAnnotationClass.<!UNRESOLVED_REFERENCE!>builder<!>()
    SuperBuilderEnum.<!UNRESOLVED_REFERENCE!>builder<!>()
    SuperBuilderObject.<!UNRESOLVED_REFERENCE!>builder<!>()
    SuperBuilderObjectFromMainPackage.<!UNRESOLVED_REFERENCE!>builder<!>()
    Outer.SuperBuilderInner.<!UNRESOLVED_REFERENCE!>builder<!>()
    Outer.SuperBuilderInnerChild.<!UNRESOLVED_REFERENCE!>builder<!>()
    Outer.SuperBuilderNested.builder().value(1).build()

    SuperBuilderAbstract.<!UNRESOLVED_REFERENCE!>builder<!>()
    SuperBuilderSealed.<!UNRESOLVED_REFERENCE!>builder<!>()
    SuperBuilderSealedImpl.builder().id(1).build()
    SuperBuilderOpen.builder().id(1).build()

    // The abstract builder type itself exists.
    val abstractBuilder: SuperBuilderAbstract.SuperBuilderAbstractBuilder<*, *>? = null
    val sealedBuilder: SuperBuilderSealed.SuperBuilderSealedBuilder<*, *> = SuperBuilderSealedImpl.builder()

    // Local classes can't have a companion object to host `builder()`.
    <!ANNOTATION_HAS_NO_EFFECT!>@SuperBuilder<!>
    class SuperBuilderLocal(val id: Int)

    SuperBuilderLocal.<!UNRESOLVED_REFERENCE!>builder<!>()
}

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, enumDeclaration, enumEntry, functionDeclaration, inner,
integerLiteral, interfaceDeclaration, localClass, localProperty, nestedClass, nullableType, objectDeclaration,
primaryConstructor, propertyDeclaration, sealed, starProjection */
