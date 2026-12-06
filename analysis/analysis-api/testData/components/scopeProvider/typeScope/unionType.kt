// LANGUAGE: +RichErrors
error class NotFound

class User(val name: String)

fun foo(o: User | NotFound) {
    println(<expr>o</expr>)
}
