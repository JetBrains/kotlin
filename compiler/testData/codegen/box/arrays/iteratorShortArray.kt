fun box(): String {
    val a = ShortArray(5)
    var x = a.iterator()
    var i = 0
    while (x.hasNext()) {
        if (a[i] != x.next()) return "Fail ShortIterator::next $i"
        i++
    }

    x = a.iterator()
    i = 0
    while (x.hasNext()) {
        if (a[i] != x.nextShort()) return "Fail ShortIterator::nextShort $i"
        i++
    }

    val erased: Iterator<Short> = a.iterator()
    i = 0
    while (erased.hasNext()) {
        if (a[i] != erased.next()) return "Fail Iterator::next $i"
        i++
    }

    if (erased !is ShortIterator) return "Fail: unsuccessful cast to ShortIterator"

    val any: Any = erased
    if (any !is Iterator<*>) return "Fail: unsuccessful cast to Iterator"

    return "OK"
}
