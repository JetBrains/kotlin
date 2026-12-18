// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +MultiPlatformProjects
// WITH_STDLIB
// OPT_IN: kotlin.ExperimentalValueClassesApi
// MODULE: common

@WillBecomeValue
expect class <!ABSENCE_OF_PRIMARY_CONSTRUCTOR_FOR_WILL_BECOME_VALUE_CLASS!>ActualizedByClass<!>

@WillBecomeValue
expect class <!ABSENCE_OF_PRIMARY_CONSTRUCTOR_FOR_WILL_BECOME_VALUE_CLASS!>ConstructorlessClassActualizedByObject<!>

@WillBecomeValue
expect abstract class AbstractActualizedByAbstractClass

@WillBecomeValue
expect sealed class SealedActualizedBySealedClass

// MODULE: platform()()(common)

@WillBecomeValue
class TargetClass(val value: Int) {
    override fun equals(other: Any?): Boolean = TODO()
    override fun hashCode(): Int = TODO()
    override fun toString(): String = TODO()
}

@WillBecomeValue
object TargetObject {
    override fun toString(): String = TODO()
}

@WillBecomeValue
abstract class TargetAbstractClass

@WillBecomeValue
sealed class TargetSealedClass

actual typealias ActualizedByClass = TargetClass

actual typealias ConstructorlessClassActualizedByObject = TargetObject

actual typealias AbstractActualizedByAbstractClass = TargetAbstractClass

actual typealias SealedActualizedBySealedClass = TargetSealedClass

/* GENERATED_FIR_TAGS: actual, classDeclaration, expect, functionDeclaration, nullableType, objectDeclaration,
primaryConstructor, propertyDeclaration, sealed, typeAliasDeclaration */
