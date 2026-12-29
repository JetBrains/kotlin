fun box(): String {
    val x = Array<Int>(5, { it } ).iterator()
    var i = 0
    while (x.hasNext()) {
        if (x.next() != i) return "Fail $i"
        i++
    }

    val any: Any = x
    if (any !is Iterator<*>) return "Fail: unsuccessful cast to Iterator"

    return "OK"
}
