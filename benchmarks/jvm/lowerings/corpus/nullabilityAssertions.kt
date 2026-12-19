package corpus

// Nested constructs between a call and a platform-typed argument: the scope of the nullability assertion on the argument
// is set by the call and passed down through blocks, try, when, casts, string templates, varargs and returns.

class Strings(private val items: List<String>) : AbstractCollection<String>() {
    override val size: Int get() = items.size
    override fun iterator(): Iterator<String> = items.iterator()
}

class Box(var value: String) {
    fun take(s: String): String = s
}

fun take(s: String): String = s
fun takeAny(a: Any): Any = a
fun takeAll(vararg s: String): Int = s.size
fun String.ext(other: String): String = this + other
inline fun <T> run2(block: () -> T): T = block()

fun barrier(c: Strings, flag: Boolean): Boolean {
    val a = c.contains(J.s())
    val b = c.contains(try { J.s() } finally { })
    val d = c.contains(if (flag) J.s() else J().m())
    val e = c.contains(when { flag -> J.s(); else -> try { J().field } catch (e: Exception) { J.staticField } })
    val f = c.contains(run { J.s() })
    val g = c.contains(run2 { J.s() })
    val h = c.contains((J.s() as CharSequence) as String)
    val i = c.contains("${J.s()}")
    val j = c.contains(J.s().let { it })
    val k = c.contains(J.s() ?: J().m())
    val l = c.containsAll(listOf(J.s(), J().m()))
    return a || b || d || e || f || g || h || i || j || k || l
}

fun plain(box: Box, flag: Boolean): String {
    val a = take(J.s())
    val b = take(try { J.s() } finally { })
    val c = take(if (flag) J.s() else J().m())
    val d = takeAll(J.s(), *arrayOf(J.s()), J().m())
    val e = takeAny((J.s() as Any) as String)
    val f = J.s().ext(J.s())
    val g = (if (flag) J.s() else J().m()).ext(try { J.s() } finally { })
    val h = box.take(run { val x: String = J.s(); x })
    box.value = if (flag) J.s() else try { J().field } finally { }
    J().field = take(J.s())
    val i = take(run2 { if (flag) return J.s(); J().m() })
    val j = (if (flag) box else Box(J.s())).take(J.s())
    val k = J.list().contains(J.s())
    val l = object { val p: String = take(when { flag -> J.s(); else -> J().m() }) }.p
    val m = { s: String -> take(s) }(J.s())
    var n = 0
    while (take(J.s()).isEmpty() && n < 1) n++
    return a + b + c + d + e + f + g + h + i + j + k + l + m
}

class Receiver(val delegate: Strings) : Collection<String> by delegate {
    fun check(flag: Boolean): Boolean = contains(if (flag) J.s() else J().m()) && delegate.contains(try { J.s() } finally { })
    val initialized: String = take(if (delegate.isEmpty()) J.s() else J().m())
}

class Table(private val map: Map<String, String>) : AbstractMap<String, String>() {
    override val entries: Set<Map.Entry<String, String>> get() = map.entries
}

fun nested(c: Strings, m: Table, flag: Boolean): Int {
    val a = c.contains(J.s() ?: "x")
    val b = c.contains(if (flag) J.s() else "x")
    val d = c.contains(when { flag -> J.s(); else -> "y" })
    val e = c.contains(try { J.s() } catch (e: Exception) { "z" })
    val f = m.containsKey(J.s() ?: "k")
    val g = m[if (flag) J.s() else "k"]
    val h = c.contains(J.s()!!)
    val i = c.contains(J.list()[0])
    val j = c.contains((if (flag) J.s() else "x") as String)
    val k = (J.s() ?: "x").length + (if (flag) J.s() else "x").length
    val l = m.containsValue(try { J().m() } finally { J.staticField = "v" })
    val n = c.contains(run2 { J.s() } ?: J().field ?: "w")
    val o = take(if (flag) J.s() else "x") + take(J.s() ?: "y") + take(try { J.s() } catch (e: Exception) { "z" })
    val p = (if (flag) Box(J.s()) else Box("q")).value
    val q = Box(if (flag) J.s() else "x").take(when { flag -> J.s(); else -> "y" })
    return listOf(a, b, d, e, f, g, h, i, j, k, l, n, o, p, q).size
}

// The assertion is not a direct argument here: it sits under a return, an assignment or a field write inside the argument.
class Holder { var text: String = "" }

fun underReturn(s: Strings, c: Boolean): String {
    s.contains(if (c) "" else return J.s())
    return ""
}

fun underAssignment(s: Strings, c: Boolean, holder: Holder): Boolean {
    var v: String = ""
    val a = s.contains(if (c) { v = J.s(); v } else "")
    val b = s.contains(if (c) { holder.text = J.s(); "" } else "")
    val d = (if (c) { v = J().m(); Box(v) } else Box("")).take(if (c) { v = J.s(); v } else "")
    val e = take(if (c) { v = J.s(); v } else "")
    return a || b || d.isEmpty() || e.isEmpty()
}

fun underReturnInReceiver(c: Boolean): String {
    val length = (if (c) Box("") else return J.s()).value.length
    return length.toString()
}
