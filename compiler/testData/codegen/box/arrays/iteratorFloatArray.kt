fun box(): String {
    val a = FloatArray(5)
    var x = a.iterator()
    var i = 0
    while (x.hasNext()) {
        if (a[i] != x.next()) return "Fail FloatIterator::next $i"
        i++
    }

    x = a.iterator()
    i = 0
    while (x.hasNext()) {
        if (a[i] != x.nextFloat()) return "Fail FloatIterator::nextFloat $i"
        i++
    }

    val erased: Iterator<Float> = a.iterator()
    i = 0
    while (erased.hasNext()) {
        if (a[i] != erased.next()) return "Fail Iterator::next $i"
        i++
    }

    if (erased !is FloatIterator) return "Fail: unsuccessful cast to FloatIterator"

    val any: Any = erased
    if (any !is Iterator<*>) return "Fail: unsuccessful cast to Iterator"

    return "OK"
}
