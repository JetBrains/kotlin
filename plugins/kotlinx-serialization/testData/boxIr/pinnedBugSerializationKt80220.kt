// TARGET_BACKEND: JVM
// WITH_STDLIB
// EXPECTED_COMPILER_CRASH: java.lang.IllegalStateException: Can't get serializer from companion's 'serializer()' function for type
// EXPECTED_COMPILER_CRASH: serializerInstance

// Pinned bug test: the compiler is expected to throw until the issue is fixed.
// Monitors if further changes will affect the current behaviour. Can be redone
// into valid test, when the issue is fixed.
// ISSUE: https://youtrack.jetbrains.com/issue/KT-80220
// A private serializer object used through a typealias from
// another file of the same module throws IllegalStateException.

// FILE: data.kt
import kotlinx.serialization.*
import kotlinx.serialization.descriptors.*
import kotlinx.serialization.encoding.*

class Data(val value: Long)

private object DataSerializer : KSerializer<Data> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("Data", PrimitiveKind.LONG)
    override fun serialize(encoder: Encoder, value: Data) = encoder.encodeLong(value.value)
    override fun deserialize(decoder: Decoder): Data = Data(decoder.decodeLong())
}

typealias DataAlias = @Serializable(with = DataSerializer::class) Data

// FILE: main.kt
import kotlinx.serialization.*
import kotlinx.serialization.json.*

@Serializable
class Holder(val data: DataAlias)

fun box(): String {
    val encoded = Json.encodeToString(Holder(Data(1)))
    if (encoded != """{"data":1}""") return "Fail: $encoded"
    return "OK"
}
