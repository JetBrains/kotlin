// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +MultiPlatformProjects
// WITH_STDLIB
// OPT_IN: kotlin.ExperimentalValueClassesApi
// MODULE: common

interface Marker

@WillBecomeValue
expect object Plain

@WillBecomeValue
expect object WithMembers {
    val value: Int
}

@WillBecomeValue
expect object WithSupertype : Marker

@WillBecomeValue
expect object ActualizedByTypeAlias

@WillBecomeValue
expect class <!ABSENCE_OF_PRIMARY_CONSTRUCTOR_FOR_WILL_BECOME_VALUE_CLASS!>ConstructorlessClassActualizedByObject<!>

expect class Holder {
    @WillBecomeValue
    object Nested
}

// MODULE: platform()()(common)

@WillBecomeValue
actual object Plain {
    override fun toString(): String = TODO()
}

@WillBecomeValue
actual object WithMembers {
    actual val value: Int get() = 1
    override fun toString(): String = TODO()
}

@WillBecomeValue
actual object WithSupertype : Marker {
    override fun toString(): String = TODO()
}

@WillBecomeValue
object TypeAliasTarget {
    override fun toString(): String = TODO()
}

actual typealias ActualizedByTypeAlias = TypeAliasTarget

@WillBecomeValue
actual object ConstructorlessClassActualizedByObject {
    override fun toString(): String = TODO()
}

actual class Holder {
    @WillBecomeValue
    actual object Nested {
        override fun toString(): String = TODO()
    }
}

/* GENERATED_FIR_TAGS: actual, classDeclaration, expect, functionDeclaration, getter, integerLiteral,
interfaceDeclaration, nestedClass, objectDeclaration, propertyDeclaration, typeAliasDeclaration */
