// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB
// LANGUAGE: +CompanionBlocks +CompanionExtensions
// ISSUE: KT-90179

enum class EntriesProperty {
    A;

    companion {
        val entries: List<String> = listOf("custom")
    }
}

enum class EntriesGetter {
    A;

    companion {
        val entries: Int get() = 1
    }
}

enum class PrivateEntries {
    A;

    companion {
        private val entries = 1
    }
}

enum class ValuesWithOtherReturnType {
    A;

    companion {
        fun values(): List<String> = listOf()
    }
}

enum class ValueOfWithOtherReturnType {
    A;

    companion {
        fun valueOf(value: String): Int = 0
    }
}

enum class SameSignatures {
    A;

    companion {
        fun values(): Array<SameSignatures> = arrayOf()
        fun valueOf(value: String): SameSignatures = A
    }
}

enum class HiddenEntries {
    A;

    companion {
        @Deprecated("", level = DeprecationLevel.HIDDEN)
        val entries = 1
    }
}

enum class LegalOverloads {
    A;

    companion {
        fun entries(): List<String> = listOf()
        fun values(n: Int): Int = n
        fun valueOf(value: Int): Int = value
        val values = 1
        val valueOf = 2
    }
}

enum class InstanceProperty {
    A;

    val entries = 1
}

enum class NestedClassifier {
    A;

    class entries
}

enum class CompanionObjectMember {
    A;

    companion object {
        val entries = 1
        fun values() = 1
    }
}

class NotAnEnum {
    companion {
        val entries = 1
        fun values() = 1
        fun valueOf(value: String) = 1
    }
}

fun usages() {
    EntriesProperty.<!OVERLOAD_RESOLUTION_AMBIGUITY!>entries<!>
    ValuesWithOtherReturnType.<!OVERLOAD_RESOLUTION_AMBIGUITY!>values<!>()
    ValueOfWithOtherReturnType.<!OVERLOAD_RESOLUTION_AMBIGUITY!>valueOf<!>("A")
    HiddenEntries.entries
}

/* GENERATED_FIR_TAGS: classDeclaration, enumDeclaration, enumEntry, functionDeclaration, getter, integerLiteral,
nestedClass, objectDeclaration, propertyDeclaration, stringLiteral */
