fun box(): String {
    val a = ByteArray(5)
    var x = a.iterator()
    var i = 0
    while (x.hasNext()) {
        if (a[i] != x.next()) return "Fail ByteIterator::next $i"
        i++
    }

    x = a.iterator()
    i = 0
    while (x.hasNext()) {
        if (a[i] != x.nextByte()) return "Fail ByteIterator::nextByte at $i"
        i++
    }

    val erased: Iterator<Byte> = a.iterator()
    i = 0
    while (erased.hasNext()) {
        if (a[i] != erased.next()) return "Fail Iterator::next at $i"
        i++
    }

    if (erased !is ByteIterator) return "Fail: unsuccessful cast to ByteIterator"

    val any: Any = erased
    if (any !is Iterator<*>) return "Fail: unsuccessful cast to Iterator"

    return "OK"
}
