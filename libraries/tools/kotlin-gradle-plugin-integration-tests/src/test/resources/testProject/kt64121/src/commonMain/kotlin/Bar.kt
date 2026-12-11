package com.example.bar

expect inline value class Bar(val value: String)

expect inline value class Foo(val value: String) {
    override fun toString(): String
}
