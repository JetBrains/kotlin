annotation class Inner(val value: String)

annotation class Outer(val inner: Inner)

@Outer(<expr>Inner("a")</expr>)
class Foo
