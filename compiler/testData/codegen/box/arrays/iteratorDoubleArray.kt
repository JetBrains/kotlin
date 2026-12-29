fun box(): String {
    val a = DoubleArray(5)
    var x = a.iterator()
    var i = 0
    while (x.hasNext()) {
        if (a[i] != x.next()) return "Fail DoubleIterator::next $i"
        i++
    }

    x = a.iterator()
    i = 0
    while (x.hasNext()) {
        if (a[i] != x.nextDouble()) return "Fail DoubleIterator::nextDouble $i"
        i++
    }

    val erased: Iterator<Double> = a.iterator()
    i = 0
    while (erased.hasNext()) {
        if (a[i] != erased.next()) return "Fail Iterator::next $i"
        i++
    }

    if (erased !is DoubleIterator) return "Fail: unsuccessful cast to DoubleIterator"

    val any: Any = erased
    if (any !is Iterator<*>) return "Fail: unsuccessful cast to Iterator"

    return "OK"
}
