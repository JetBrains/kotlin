fun usage() {
    val withReceiver: String.() -> Int = { length }
    val withoutReceiver: (String) -> Int = { it.length }
    with(1) { inc() }
}
