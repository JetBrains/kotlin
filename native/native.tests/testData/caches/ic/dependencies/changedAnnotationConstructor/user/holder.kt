package user

import base.*

@Ann(1)
class Holder {
    @Outer(Ann(2))
    fun answer(): Int = 42
}
