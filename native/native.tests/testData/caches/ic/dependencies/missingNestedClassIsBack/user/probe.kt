package user

import base.Outer

fun probe(): Int = Outer.Nested().answer()
