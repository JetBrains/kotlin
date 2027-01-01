// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB
// ISSUE: KT-93244
// FILE: test.kt
import kotlinx.serialization.*

class NonSerializable

@Serializable
class AfterContextual(
    @Contextual val a: Any,
    val b: <!SERIALIZER_NOT_FOUND("NonSerializable")!>NonSerializable<!>,
)

@Serializable
class AfterPolymorphic(
    @Polymorphic val a: Any,
    val b: <!SERIALIZER_NOT_FOUND("NonSerializable")!>NonSerializable<!>,
)

@Serializable
class BeforeContextual(
    val a: <!SERIALIZER_NOT_FOUND("NonSerializable")!>NonSerializable<!>,
    @Contextual val b: Any,
)

@Serializable
class BeforePolymorphic(
    val a: <!SERIALIZER_NOT_FOUND("NonSerializable")!>NonSerializable<!>,
    @Polymorphic val b: Any,
)

/* GENERATED_FIR_TAGS: classDeclaration, primaryConstructor, propertyDeclaration */
