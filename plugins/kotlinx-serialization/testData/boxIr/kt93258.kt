// LANGUAGE: +CompanionBlocks +CompanionExtensions
// WITH_STDLIB
// ISSUE: KT-93258

import kotlinx.serialization.*
import kotlinx.serialization.json.*
import kotlinx.serialization.builtins.*
import kotlinx.serialization.descriptors.SerialDescriptor

@Serializable
data class CompaninonBlock(val a: Int = 0) {
    companion {
        val a: String get() = "42"
    }
}

@Serializable
data class CompaninonBlockFieldBacked(val a: Int = 0) {
    companion {
        val a: String = "42"
    }
}

@Serializable
data class CompaninonObject(val a: Int = 0) {
    companion object {
        val a: String get() = "42"
    }
}

@Serializable
data class CompaninonExtension(val a: Int = 0)
companion val CompaninonExtension.a: String get() = "42"

@Serializable
data class CompanionBlockWithTransient(val a: Int = 0) {
    companion {
        @Transient
        val a: String get() = "42"
    }
}

@Serializable
data class FunnyProperties(val a: Int = 0) {
    companion {
        val descriptor: SerialDescriptor get() = TODO()
    }
}

fun <T> test(value: T, serializer: KSerializer<T>): String {
    val expected = "{}"
    val encoded = Json.encodeToString(serializer, value)
    if (encoded != expected) return "FAIL encode failed: expected $expected, encoded: $encoded"
    val decoded = Json.decodeFromString(serializer, expected)
    if (decoded != value) return "FAIL decode failed: expected $value, decoded: $decoded"
    val nonDefaultStr = """{"a": 42}"""
    // Just check there are no errors
    try {
        val _ = Json.decodeFromString(serializer, nonDefaultStr)
    } catch (t: Throwable) {
        return "FAIL decode from $nonDefaultStr failed with: $t"
    }
    return "OK"
}

fun box(): String {
    test(CompaninonBlock(), CompaninonBlock.serializer()).let { if (it != "OK") return it }
    test(CompaninonBlockFieldBacked(), CompaninonBlockFieldBacked.serializer()).let { if (it != "OK") return it }
    test(CompanionBlockWithTransient(), CompanionBlockWithTransient.serializer()).let { if (it != "OK") return it }
    test(CompaninonExtension(), CompaninonExtension.serializer()).let { if (it != "OK") return it }
    test(CompaninonObject(), CompaninonObject.serializer()).let { if (it != "OK") return it }
    test(FunnyProperties(), FunnyProperties.serializer()).let { if (it != "OK") return it }
    return "OK"
}
