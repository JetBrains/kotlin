// LANGUAGE: +RichErrors
error class NotFound

fun <T : CharSequence | NotFound> consume(value: <expr>T</expr>) {}
