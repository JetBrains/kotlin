// IGNORE_ANNOTATIONS

inline value class IK(val x: Int)
inline value class IV(val x: Double)

inline value class InlineMapEntry(private val e: Map.Entry<IK, IV>) : Map.Entry<IK, IV> {
    override val key: IK get() = e.key
    override val value: IV get() = e.value
}
