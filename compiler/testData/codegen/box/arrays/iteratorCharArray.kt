fun box(): String {
    val a = CharArray(5)
    var x = a.iterator()
    var i = 0
    while (x.hasNext()) {
        if (a[i] != x.next()) return "Fail CharIterator::next $i"
        i++
    }

    x = a.iterator()
    i = 0
    while (x.hasNext()) {
        if (a[i] != x.nextChar()) return "Fail CharIterator::nextChar $i"
        i++
    }

    var erased: Iterator<Char> = a.iterator()
    i = 0

    while (erased.hasNext()) {
        if (a[i] != erased.next()) return "Fail Iterator::next $i"
        i++
    }

    if (erased !is CharIterator) return "Fail: unsuccessful cast to CharIterator"

    val any: Any = erased
    if (any !is Iterator<*>) return "Fail: unsuccessful cast to Iterator"

    return "OK"
}
