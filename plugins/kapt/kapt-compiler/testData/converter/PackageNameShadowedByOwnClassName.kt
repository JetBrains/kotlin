package test.generation

class test {
    val samePackageType: Names? = null

    fun returnsOwnType(): test? = null

    inner class Inner {
        val innerSamePackageType: Names? = null

        fun returnsEnclosingType(): test? = null
    }
}

class Names
