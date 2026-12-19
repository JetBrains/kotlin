package corpus

// Overrides and uses of the declarations of valueClasses.kt in a file that is lowered after it, and declarations
// that valueClasses.kt does not refer to.

interface LaterMeasured : Measured {
    fun later(feet: Feet): Feet
    override fun describe(): String = "later $amount"
}

@JvmInline
value class Yards(override val amount: Int) : LaterMeasured {
    override fun scaled(by: Int): Yards = Yards(amount * by)
    override fun later(feet: Feet): Feet = Feet(feet.amount + amount * 3)
    fun toFeet(): Feet = Feet(amount * 3)
}

class LaterTaker : AbstractTaker<Feet>(), Converter<Name>, FeetAction {
    override fun take(value: Feet): String = "later$value"
    override fun give(): Nothing = throw IllegalStateException()
    override fun convert(value: Name): Name = Name(value.text + "!")
    override fun act(feet: Feet): Feet = feet.scaled(2)
}

class LaterPlain(val yards: Yards) : Measured by yards {
    fun sum(feet: Feet, plain: Plain = Plain(feet, null)): Feet = plain.give().plus(feet, extra = yards.toFeet())
}

open class LaterGeneric<T>(val value: T) {
    open fun get(): T = value
    open fun set(other: T): Boolean = other == value
}

class LaterFeetGeneric(feet: Feet) : LaterGeneric<Feet>(feet) {
    override fun get(): Feet = super.get().scaled(2)
    override fun set(other: Feet): Boolean = other == value || super.set(other)
}

fun laterValueClasses(feet: Feet, name: Name): String {
    val taker = LaterTaker()
    val abstractTaker: AbstractTaker<Feet> = taker
    val yards = Yards(feet.amount)
    val measured: Measured = yards
    val generic: LaterGeneric<Feet> = LaterFeetGeneric(feet)
    return taker.take(feet) + abstractTaker.takeFeet(feet) + taker.convert(name) + taker.convertNullable(null) + taker.act(feet) +
            yards.later(feet) + yards.describe() + measured.scaled(2) + LaterPlain(yards).sum(feet) + LaterPlain(yards).describe() +
            generic.get() + generic.set(feet) + Sized.LARGE.grown(yards.toFeet()) + Plain(1, "p").take(feet, name) +
            Exposed(feet).notExposed(feet) + (yards == Yards(1)) + (feet == yards.toFeet())
}
