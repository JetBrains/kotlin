// LANGUAGE: +RichErrors
error class Error<caret>Class(val x: Int) : RichError() {
    fun member(): Int = x
}
