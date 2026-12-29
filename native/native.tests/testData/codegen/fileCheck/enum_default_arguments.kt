// TARGET_BACKEND: NATIVE
// FILECHECK_STAGE: CStubs

// An entry that uses a default argument calls the default argument stub. The stub is not a trivial enum constructor,
// thus the enum class gets an initializer. A default value that no entry uses has no effect.
// CHECK-NOT: @"state_global$DefaultNotUsed"
// CHECK: @"state_global$DefaultUsed" = internal global
// CHECK-NOT: @"state_global$DefaultNotUsed"

enum class DefaultNotUsed(val x: Int = 7) { A(1), B(2) }

enum class DefaultUsed(val x: Int = 7) { A, B(2) }

fun box(): String {
    if (DefaultNotUsed.A.x != 1 || DefaultNotUsed.B.x != 2) return "FAIL DefaultNotUsed"
    if (DefaultUsed.A.x != 7 || DefaultUsed.B.x != 2) return "FAIL DefaultUsed"
    return "OK"
}
