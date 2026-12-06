// LANGUAGE: +InlineClasses

interface IValue {
    val value: Int
}

inline value class TestOverriding(override val value: Int) : IValue

inline value class TestPublic(val value: Int)

inline value class TestInternal(internal val value: Int)

inline value class TestPrivate(private val value: Int)