// TARGET_BACKEND: JVM
// WITH_STDLIB
// EXPECTED_COMPILER_CRASH: java.lang.IllegalStateException: Serializer for element of type
// EXPECTED_COMPILER_CRASH: findTypeSerializerOrContext

// Pinned bug test: the compiler is expected to throw until the issue is fixed.
// Monitors if further changes will affect the current behaviour. Can be redone
// into valid test, when the issue is fixed.
// ISSUE: https://youtrack.jetbrains.com/issue/KT-62141
// A serializable class extending a generic serializable base with a type argument
// that has no serializer throws IllegalStateException. Per KT-57121 a diagnostic is expected.

import kotlinx.serialization.*
import kotlinx.serialization.descriptors.*
import kotlinx.serialization.encoding.*
import kotlinx.serialization.json.*
import kotlinx.serialization.modules.*

class Data(val text: String)

object DataSerializer : KSerializer<Data> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("Data", PrimitiveKind.STRING)
    override fun deserialize(decoder: Decoder): Data = Data(decoder.decodeString())
    override fun serialize(encoder: Encoder, value: Data) = encoder.encodeString(value.text)
}

@Serializable
abstract class Base<T> {
    abstract val value: T?
}

@Serializable
data class Child(@Contextual override val value: Data?) : Base<Data>()

fun box(): String {
    val json = Json { serializersModule = SerializersModule { contextual(DataSerializer) } }
    val encoded = json.encodeToString(Child(Data("x")))
    if (encoded != """{"value":"x"}""") return "Fail: $encoded"
    return "OK"
}
