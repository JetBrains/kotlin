// MODULE: main
// FILE: pkg/InEnum.kt
package pkg

enum class InEnum {
    A, B;

    companion object {
        fun first(): InEnum = A
    }
}
