// LANGUAGE: +LateinitVals
// LIBRARY_PLATFORMS: JVM
class Foo {
    @get:JvmName("renamedGetter")
    @set:JvmName("renamedSetter")
    lateinit val renamed: String

    @get:Synchronized
    @set:Synchronized
    lateinit val synchronized: String

    companion object {
        lateinit val inCompanion: String

        @JvmStatic
        lateinit val staticInCompanion: String

        private lateinit val privateInCompanion: String
    }
}

object Obj {
    lateinit val inObject: String

    @JvmStatic
    lateinit val staticInObject: String
}

interface WithCompanion {
    companion object {
        lateinit val inInterfaceCompanion: String
    }
}
