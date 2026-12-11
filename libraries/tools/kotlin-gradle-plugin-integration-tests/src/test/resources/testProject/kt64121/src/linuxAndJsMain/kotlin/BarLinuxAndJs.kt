package com.example.bar

actual inline value class Bar actual constructor(actual val value: String){
    override fun toString(): String {
        return value
    }
}

actual inline value class Foo actual constructor(actual val value: String){
    actual override fun toString(): String {
        return value
    }
}
