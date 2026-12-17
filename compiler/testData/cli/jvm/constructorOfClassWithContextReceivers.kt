// Library part (built by Kotlin 1.9.23 with `-language-version 1.9 -Xcontext-receivers`)

//package lib
//
//class Logger
//
//context(Logger)
//open class WithContextReceivers(val x: Int) {
//    constructor() : this(0)
//}

// Main part

package use

import lib.Logger
import lib.WithContextReceivers

context(logger: Logger)
fun calls(): Int {
    val primary = WithContextReceivers(1)
    val secondary = WithContextReceivers()
    return primary.x + secondary.x
}

context(logger: Logger)
fun reference() = ::WithContextReceivers

class Subclass : WithContextReceivers(1)

fun type(value: WithContextReceivers): Int = value.x
