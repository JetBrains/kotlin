open class Base

interface Interface

class SecondaryOnly : Base {
    constructor() : super()
}

fun container() {
    val anonymous = object : Base(), Interface {}

    class LocalSecondaryOnly : Base {
        constructor() : super()
    }
}
