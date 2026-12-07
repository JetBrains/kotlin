// MAIN_FILE_NAME: Owner
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtClass
// FILE: Box.kt
class Box<T>

fun box(): Box<String> = Box()

// FILE: Owner.kt
class Owner<Box> {
    fun classType() = box()

    fun classTypeArgument() = listOf(box())

    fun <Box> functionTypeParameterClash() = box()

    fun typeParameterType(value: Box): Box = value
}
