// TARGET_BACKEND: JVM
// WITH_STDLIB

// Pinned bug test: asserts the current (buggy) behaviour. Monitors if further changes
// will affect it. Can possibly be redone into a valid test, when the issue is fixed.
// ISSUE: https://github.com/Kotlin/kotlinx.serialization/issues/2489
// @Contextual on a type position is ignored when class has @Serializable(with = ...),
// however the same annotation on the property position works.

import kotlinx.serialization.*
import kotlinx.serialization.descriptors.*
import kotlinx.serialization.encoding.*
import kotlinx.serialization.json.*
import kotlinx.serialization.modules.*

object ClassSerializer : KSerializer<Inner> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("Inner", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: Inner) = encoder.encodeString("class:${value.x}")
    override fun deserialize(decoder: Decoder): Inner = Inner(decoder.decodeString().removePrefix("class:").toInt())
}

@Serializable(with = ClassSerializer::class)
class Inner(val x: Int)

object ContextualSerializer : KSerializer<Inner> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("ContextualInner", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: Inner) = encoder.encodeString("contextual:${value.x}")
    override fun deserialize(decoder: Decoder): Inner = Inner(decoder.decodeString().removePrefix("contextual:").toInt())
}

@Serializable
class TypePositionHolder(val inner: @Contextual Inner)

@Serializable
class PropertyPositionHolder(@Contextual val inner: Inner)

fun box(): String {
    val json = Json { serializersModule = SerializersModule { contextual<Inner>(ContextualSerializer) } }
    val byType = json.encodeToString(TypePositionHolder(Inner(42)))
    if (byType != """{"inner":"class:42"}""") return "Fail on type: $byType"
    val byProperty = json.encodeToString(PropertyPositionHolder(Inner(42)))
    if (byProperty != """{"inner":"contextual:42"}""") return "Fail on property: $byProperty"
    return "OK"
}
