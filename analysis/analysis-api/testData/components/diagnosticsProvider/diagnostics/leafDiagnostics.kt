fun takeInt(x: Int) {}

fun spread(array: IntArray) {
    takeInt(*array)
}

public public fun repeatedModifier() {}

class WithRepeatedModifier {
    private private val property: Int = 0
}

class WithoutGetValue

val delegatedWithoutGetValue: Int by WithoutGetValue()

abstract fun abstractTopLevelFunction()
