// LANGUAGE: +RichErrors
// ISSUE: KT-92510
error class NotFound

class User(var name: String)

class Box(var user: User)

val user = User("initial")
val theBox = Box(User("initial"))

fun find(ok: Boolean): User | NotFound = if (ok) user else NotFound()
fun findBox(ok: Boolean): Box | NotFound = if (ok) theBox else NotFound()

var sideEffects = 0

fun value(s: String): String {
    sideEffects++
    return s
}

fun box(): String {
    find(false)|.name = value("fail")
    if (user.name != "initial") return "FAIL 1: ${user.name}"
    if (sideEffects != 0) return "FAIL 2: rhs evaluated on error path"

    find(true)|.name = value("O")
    if (user.name != "O") return "FAIL 3: ${user.name}"
    if (sideEffects != 1) return "FAIL 4: $sideEffects"

    findBox(true)|.user|.name = "K"
    if (theBox.user.name != "K") return "FAIL 5: ${theBox.user.name}"

    findBox(false)|.user = User("fail")
    if (theBox.user.name != "K") return "FAIL 6: ${theBox.user.name}"

    return user.name + theBox.user.name
}
