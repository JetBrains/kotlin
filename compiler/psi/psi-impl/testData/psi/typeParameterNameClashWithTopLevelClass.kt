class Box

fun box(): Box = Box()

class Owner<Box> {
    fun classType() = box()

    fun typeParameterType(value: Box): Box = value
}
