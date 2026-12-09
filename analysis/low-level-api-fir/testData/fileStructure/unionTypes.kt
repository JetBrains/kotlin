/* RootStructureElement */error class E(val code: Int)/* DeclarationStructureElement */ {/* ClassDeclarationStructureElement */
    fun describe(): String = "E$code"/* DeclarationStructureElement */
}

typealias Res<T> = List<T> | E/* DeclarationStructureElement */

fun <T : CharSequence | E> unionTypes(a: String | E, b: (String | E)?, c: Res<T>): Int | E {/* DeclarationStructureElement */
    val local: String | E = a
    return if (local is String) local.length else E(0)
}

class C(val property: String | E)/* DeclarationStructureElement */ {/* ClassDeclarationStructureElement */
    fun member(p: List<String | E>): String? | E = null/* DeclarationStructureElement */
}
