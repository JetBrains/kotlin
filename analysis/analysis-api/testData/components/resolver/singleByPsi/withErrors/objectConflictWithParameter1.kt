fun f(Config: Int) {
    object Config {
        class Inner {
            fun g() = <expr>Config</expr>
        }
    }
}
