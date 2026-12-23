// TARGET_BACKEND: JVM
// WITH_STDLIB

// Pinned bug test: asserts the current (buggy) behaviour. Monitors if further changes
// will affect it. Can possibly be redone into a valid test, when the issue is fixed.
// ISSUE: https://github.com/Kotlin/kotlinx.serialization/issues/2196
// @Contextual loses priority over @UseSerializers when used on generic argument types.

@file:UseSerializers(FileLevelSerializer::class)

import kotlinx.serialization.*
import kotlinx.serialization.descriptors.*
import kotlinx.serialization.encoding.*
import kotlinx.serialization.json.*
import kotlinx.serialization.modules.*

class Data

@Serializable
class Holder(val items: List<@Contextual Data>)

object FileLevelSerializer : KSerializer<Data> {
    override val descriptor: SerialDescriptor get() = TODO("descriptor-file-level")
    override fun serialize(encoder: Encoder, value: Data) = TODO("serialize-file-level")
    override fun deserialize(decoder: Decoder): Data = TODO("deserialize-file-level")
}

object ModuleSerializer : KSerializer<Data> {
    override val descriptor: SerialDescriptor get() = TODO("descriptor-module")
    override fun serialize(encoder: Encoder, value: Data) = TODO("serialize-module")
    override fun deserialize(decoder: Decoder): Data = TODO("deserialize-module")
}

fun box(): String {
    val json = Json { serializersModule = serializersModuleOf(ModuleSerializer) }
    try {
        json.encodeToString(Holder(listOf(Data())))
        return "Fail: encode succeeded"
    } catch (e: NotImplementedError) {
        if (e.message == "An operation is not implemented: descriptor-file-level") return "OK"
        return "Fail: ${e.message}"
    }
}
