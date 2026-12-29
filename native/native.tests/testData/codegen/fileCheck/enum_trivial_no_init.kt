// TARGET_BACKEND: NATIVE
// FILECHECK_STAGE: CStubs

// Access to a trivial enum entry must not check the initialization state of the enum class.
// Only ENTRIES has a lazy initializer, VALUES is a constant array.
// CHECK-NOT: @CallInitGlobalPossiblyLock({{.*}}@"state_global$Simple"

enum class Simple { A, B, C }

// CHECK-LABEL: define ptr @"kfun:#box(){}kotlin.String"
fun box(): String {
    val a = Simple.A
    val c = Simple.C
    if (a.name != "A" || a.ordinal != 0) return "FAIL 1"
    if (c.name != "C" || c.ordinal != 2) return "FAIL 2"
    if (Simple.valueOf("B") !== Simple.B) return "FAIL 3"
    if (Simple.entries.size != 3 || Simple.values()[2] !== Simple.C) return "FAIL 4"
    return "OK"
}
