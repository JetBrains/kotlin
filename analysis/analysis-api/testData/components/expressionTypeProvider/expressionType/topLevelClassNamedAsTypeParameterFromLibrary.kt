// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: lib.kt
class Box

fun box(): Box = Box()

class Owner<Box> {
    fun classType() = box()
}

// MODULE: main(lib)
// FILE: main.kt
fun test(owner: Owner<String>) {
    <expr>owner.classType()</expr>
}
