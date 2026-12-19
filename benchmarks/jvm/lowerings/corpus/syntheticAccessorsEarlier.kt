package corpus

class EarlierMeters(val m: Meters) {
    constructor(a: Meters, b: Meters) : this(Meters(a.value + b.value))
}

fun usesLaterFiles(): Int =
    WithMeters(Meters(1)).distance.value + WithMeters(Meters(1), Meters(2)).distance.value + SealedLaterUser().x
