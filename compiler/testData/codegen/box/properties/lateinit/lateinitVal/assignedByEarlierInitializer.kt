// LANGUAGE: +LateinitVals

class WithPropertyInitializer {
    val eager: Int = initialize()

    lateinit val value: String

    fun initialize(): Int {
        value = "O"
        return 1
    }
}

object Singleton {
    val eager: Int = initialize()

    lateinit val value: String

    fun initialize(): Int {
        value = "K"
        return 1
    }
}

fun box(): String = WithPropertyInitializer().value + Singleton.value
