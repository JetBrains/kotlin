// MODULE: main
// EXCLUDE: a.*, b.**, c.Class?
// FILE: a/A.kt
package a

class A {
    fun member() {}
}

// FILE: a/nested/ANested.kt
package a.nested

class ANested

// FILE: b/B.kt
package b

class B

// FILE: b/nested/BNested.kt
package b.nested

class BNested

// FILE: c/C.kt
package c

class Class1

class Class22

class Class
