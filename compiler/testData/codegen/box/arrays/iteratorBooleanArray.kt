fun box(): String {
    val a = BooleanArray(5)
    var x = a.iterator()
    var i = 0
    while (x.hasNext()) {
        if (a[i] != x.next()) return "Fail BooleanIterator::next at $i"
        i++
    }

    x = a.iterator()
    i = 0
    while (x.hasNext()) {
        if (a[i] != x.nextBoolean()) return "Fail BooleanIterator::nextBoolean at $i"
        i++
    }

    val erased: Iterator<Boolean> = a.iterator()
    i = 0
    while (erased.hasNext()) {
        if (a[i] != erased.next()) return "Fail Iterator::next at $i"
        i++
    }

    if (erased !is BooleanIterator) return "Fail: unsuccessful cast to BooleanIterator"

    val any: Any = erased
    if (any !is Iterator<*>) return "Fail: unsuccessful cast to Iterator"

    return "OK"
}
