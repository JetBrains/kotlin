// ISSUE: KT-89583
// WITH_STDLIB

sealed class Maybe<out T> {
    class Just<T>(val value: T) : Maybe<T>()
    object None : Maybe<Nothing>()
}

class LifetimedValueSource<T>(var v: T?)

var <T> LifetimedValueSource<T>.maybeValue: Maybe<T>
    get() = v?.let { Maybe.Just(it) } ?: Maybe.None
    set(value) {
        when (value) {
            is Maybe.Just -> v = value.value
            is Maybe.None -> v = null
        }
    }

var <T> LifetimedValueSource<T>.maybeValueInLambda: Maybe<T>
    get() = maybeValue
    set(value) {
        run {
            if (value is Maybe.Just) v = value.value else v = null
            val casted = value as? Maybe.Just
            v = casted?.value
        }
    }

var <T> LifetimedValueSource<T>.maybeValueWithLocals: Maybe<T>
    get() = maybeValue
    set(value) {
        val local: Maybe<T> = value
        val list: List<Maybe<T>> = listOf(local)
        for (element: Maybe<T> in list) {
            val (just: Maybe.Just<T>?, none: Boolean) = Pair(element as? Maybe.Just<T>, element is Maybe.None)
            v = if (none) null else just?.value
        }
        fun localFun(m: Maybe<T>): T? = (m as? Maybe.Just<T>)?.value
        val ref: (Maybe<T>) -> T? = ::localFun
        v = ref(local)
    }

fun box(): String {
    val source = LifetimedValueSource<String>(null)
    source.maybeValue = Maybe.Just("O")
    if (source.v != "O") return "Fail 1: ${source.v}"
    source.maybeValue = Maybe.None
    if (source.v != null) return "Fail 2: ${source.v}"
    source.maybeValueInLambda = Maybe.Just("K")
    if (source.v != "K") return "Fail 3: ${source.v}"
    source.maybeValueInLambda = Maybe.None
    if (source.v != null) return "Fail 4: ${source.v}"
    source.maybeValueWithLocals = Maybe.Just("OK")
    if (source.v != "OK") return "Fail 5: ${source.v}"
    source.maybeValueWithLocals = Maybe.None
    if (source.v != null) return "Fail 6: ${source.v}"
    return "OK"
}
