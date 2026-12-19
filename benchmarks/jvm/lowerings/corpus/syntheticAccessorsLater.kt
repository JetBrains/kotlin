package corpus

class LaterMeters(val m: Meters) {
    constructor(a: Meters, b: Meters) : this(Meters(a.value + b.value))
    fun again(): LaterMeters = LaterMeters(m, m)
}

class LaterSealedUser : Sealed(7)
class SealedLaterUser : Sealed(8, 9)

fun usesEarlierFromLater(): Int = EarlierMeters(Meters(1), Meters(2)).m.value + WithMeters(Meters(4)).copy().distance.value
