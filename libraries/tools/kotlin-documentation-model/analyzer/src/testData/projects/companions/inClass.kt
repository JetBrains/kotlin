// MODULE: main
// FILE: pkg/InClass.kt
package pkg

class InClass {
    companion object {
        fun create(): InClass = InClass()

        class Nested
    }
}
