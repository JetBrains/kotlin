class A

typealias AliasToA = A

fun AliasToA.onAliasToA() {}
fun A.onA() {}

fun test(a: AliasToA) {
    a.<caret>
}
