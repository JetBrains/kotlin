// WITH_STDLIB
// The static synthetic accessor keeps the encoded inline class of the extension receiver.

class Outer {
    private fun UInt.priv(): Int = toInt()

    inner class Inner {
        fun use(u: UInt): Int = u.priv()
    }
}

// METHOD : Outer.access$priv-WZ4Q5Ns(LOuter;I)I
// VARIABLE : NAME=$this TYPE=LOuter;
// VARIABLE : NAME=$v$c$kotlin$_UInt$$$receiver TYPE=I
