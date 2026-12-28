// LANGUAGE: +WhenGuards -SmartCastsFromAdjacentWhenConditions

sealed interface Animal {
    class Cat(val name: String?) : Animal
}

fun pick(value: Any?): Boolean = true
fun pick(value: String): Boolean = false

fun guarded(a: Animal) = when (a) {
    is Animal.Cat if a.name == null -> 0
    is Animal.Cat if pick(a.name) -> 1
    else -> 2
}

fun subjectless(a: Animal) = when {
    a is Animal.Cat && a.name == null -> 0
    a is Animal.Cat && pick(a.name) -> 1
    else -> 2
}

fun box(): String {
    val cat = Animal.Cat("x")
    val guardedResult = guarded(cat)
    val subjectlessResult = subjectless(cat)
    if (guardedResult != 1 || subjectlessResult != 1) return "Fail: guarded=$guardedResult, subjectless=$subjectlessResult"
    return "OK"
}
