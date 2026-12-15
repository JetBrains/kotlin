package com.example

fun interface Action {
    fun run(x: String)
}

fun takesAction(action: Action) {}
