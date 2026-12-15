package com.example

fun interface Action {
    fun run(x: Int)
}

fun takesAction(action: Action) {}
