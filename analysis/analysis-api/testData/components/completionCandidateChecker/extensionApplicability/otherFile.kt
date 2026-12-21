// FILE: extensions.kt
package extensions

import A
import B

fun A.onAFromOtherFile() {}
fun B.onBFromOtherFile() {}

// FILE: main.kt
class A
class B

fun A.onA() {}

fun test(a: A) {
    a.<caret>
}
