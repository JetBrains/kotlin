// LANGUAGE: +CompanionBlocks

annotation class Foo(val value: String = DEFAULT, val number: Int = NUMBER + 1) {
    companion {
        const val DEFAULT = "default"
        const val NUMBER = 42
    }
}

@Foo(Foo.DEFAULT + "!", Foo.NUMBER)
class Usage
