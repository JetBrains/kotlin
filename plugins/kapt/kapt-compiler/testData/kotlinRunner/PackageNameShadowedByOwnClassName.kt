package test.generation

@Target(AnnotationTarget.CLASS)
annotation class Marker

@Marker
class test {
    val samePackageType: Names? = null

    fun returnsOwnType(): test? = null

    inner class Inner {
        val innerSamePackageType: Names? = null

        fun returnsEnclosingType(): test? = null
    }
}

class Names
