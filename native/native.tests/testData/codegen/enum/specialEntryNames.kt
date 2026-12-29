import kotlin.enums.enumEntries

enum class E {
    VALUES, ENTRIES, companion, INSTANCE, ENTRY_VALUES;

    companion object {
        val x = 42
    }
}

fun box(): String {
    if (E.VALUES.ordinal != 0 || E.ENTRIES.ordinal != 1 || E.companion.ordinal != 2 || E.INSTANCE.ordinal != 3) return "FAIL 1"
    if (E.ENTRY_VALUES.ordinal != 4) return "FAIL 2"
    if (E.values().size != 5 || E.entries.size != 5) return "FAIL 3"
    if (enumEntries<E>()[2] !== E.companion) return "FAIL 4"
    if (E.valueOf("companion") !== E.companion) return "FAIL 5"
    if (E.x != 42) return "FAIL 6"
    return "OK"
}
