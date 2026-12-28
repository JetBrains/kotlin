fun box(): String {
    val a = LongArray(5)
    var x = a.iterator()
    var i = 0
    while (x.hasNext()) {
        if (a[i] != x.next()) return "Fail LongIterator::next $i"
        i++
    }

    x = a.iterator()
    i = 0
    while (x.hasNext()) {
        if (a[i] != x.nextLong()) return "Fail LongIterator::nextLong $i"
        i++
    }

    val erased: Iterator<Long> = a.iterator()
    i = 0
    while (erased.hasNext()) {
        if (a[i] != erased.next()) return "Fail Iterator::next $i"
        i++
    }

    if (erased !is LongIterator) return "Fail: unsuccessful cast to LongIterator"

    val any: Any = erased
    if (any !is Iterator<*>) return "Fail: unsuccessful cast to Iterator"

    return "OK"
}
