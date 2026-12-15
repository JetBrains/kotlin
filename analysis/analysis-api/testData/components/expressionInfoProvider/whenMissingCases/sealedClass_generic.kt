sealed class Result<out T>

class Success<T>(val value: T) : Result<T>()
class Failure(val message: String) : Result<Nothing>()

fun test(result: Result<String>) {
    <caret>when (result) {
    }
}
