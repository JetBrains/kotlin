// MODULE: lib
// FILE: com/example/A.kt
package com.example

class A

// MODULE: main(lib)
// FILE: sample/Test.kt
package sample

import com.example.A

/**
 * Links [com.example.A] and [A]
 */
fun f() = 0
