// MODULE: main
// EXCLUDE_ANNOTATED_WITH: test.Hidden
// FILE: test/Container.kt
package test

annotation class Hidden

class Container @Hidden constructor() {
    constructor(x: Int) : this()
}

class SecondaryHidden {
    @Hidden
    constructor(x: String)

    constructor(x: Int)
}
