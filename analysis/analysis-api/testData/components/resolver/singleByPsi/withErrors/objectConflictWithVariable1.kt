fun f() {
    val Config = 1
    object Config {
        class Inner {
            fun g() = <expr>Config</expr>
        }
    }
}
