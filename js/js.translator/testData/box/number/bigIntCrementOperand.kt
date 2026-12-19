// TARGET_BACKEND: JS_IR, JS_IR_ES6
// KJS_WITH_FULL_RUNTIME
// ONLY_DEV

private fun incrementOperand(value: Long): Long = value.inc()
private fun decrementOperand(value: Long): Long = value.dec()
private fun incrementULong(value: ULong): ULong = value.inc()
private fun decrementULong(value: ULong): ULong = value.dec()

fun box(): String {
    val next = incrementOperand(5L)
    if (next != 6L) return "increment operand: $next"
    val previous = decrementOperand(5L)
    if (previous != 4L) return "decrement operand: $previous"
    val unsignedNext = incrementULong(5UL)
    if (unsignedNext != 6UL) return "unsigned increment operand: $unsignedNext"
    val unsignedPrevious = decrementULong(5UL)
    if (unsignedPrevious != 4UL) return "unsigned decrement operand: $unsignedPrevious"
    return "OK"
}

// CHECK_CALLED_IN_SCOPE: scope=box function=incrementOperand
// CHECK_CALLED_IN_SCOPE: scope=box function=decrementOperand
// CHECK_CALLED_IN_SCOPE: scope=box function=incrementULong
// CHECK_CALLED_IN_SCOPE: scope=box function=decrementULong
// CHECK_NOT_CALLED_IN_SCOPE: scope=incrementOperand function=get_ONE TARGET_BACKENDS=JS_IR_ES6
// CHECK_NOT_CALLED_IN_SCOPE: scope=decrementOperand function=get_ONE TARGET_BACKENDS=JS_IR_ES6
// CHECK_NOT_CALLED_IN_SCOPE: scope=incrementULong function=get_ONE TARGET_BACKENDS=JS_IR_ES6
// CHECK_NOT_CALLED_IN_SCOPE: scope=decrementULong function=get_ONE TARGET_BACKENDS=JS_IR_ES6
// CHECK_CALLED_IN_SCOPE: scope=incrementOperand function=get_ONE TARGET_BACKENDS=JS_IR
// CHECK_CALLED_IN_SCOPE: scope=decrementOperand function=get_ONE TARGET_BACKENDS=JS_IR
// CHECK_CALLED_IN_SCOPE: scope=incrementULong function=get_ONE TARGET_BACKENDS=JS_IR
// CHECK_CALLED_IN_SCOPE: scope=decrementULong function=get_ONE TARGET_BACKENDS=JS_IR
