// Each type parameter is bounded by the previous one, and the return type is erased through the whole chain
class LongBoundChain<T0, T1 : T0, T2 : T1, T3 : T2, T4 : T3, T5 : T4, T6 : T5, T7 : T6, T8 : T7, T9 : T8, T10 : T9, T11 : T10, T12 : T11, T13 : T12, T14 : T13, T15 : T14, T16 : T15, T17 : T16, T18 : T17, T19 : T18, T20 : T19, T21 : T20, T22 : T21, T23 : T22, T24 : T23, T25 : T24, T26 : T25, T27 : T26, T28 : T27, T29 : T28, T30 : T29> {
    fun <V : Any> longBoundChainAndReturnType(v: V): T30? = null

    fun <V> longBoundChainAndReturnType(v: V): String = ""
}
