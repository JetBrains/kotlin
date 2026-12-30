// WITH_STDLIB

import kotlin.reflect.KFunction1

open class CBase
class CSub1 : CBase()

fun kfunToFun(kf: KFunction1<Int, String>): Function1<Int, String> = kf

fun takeBase(b: CBase): Int = b.hashCode()

fun passSubToClass(s: CSub1): Int = takeBase(s)

// 1 CHECKCAST kotlin/jvm/functions/Function1
// 1 CHECKCAST CBase
