// TARGET_BACKEND: NATIVE
// FILECHECK_STAGE: CStubs

// The entries of a C enum have constant values. Thus, they are constant objects, and an access to an entry
// does not check the initialization state of the enum class.
// CHECK-DAG: @"kvar:cenum.E.$ENTRY$A#internal" = internal global ptr @{{[0-9]+}}
// CHECK-DAG: @"kvar:cenum.E.$ENTRY$B#internal" = internal global ptr @{{[0-9]+}}
// CHECK-DAG: @"kvar:cenum.E.$ENTRY$C#internal" = internal global ptr @{{[0-9]+}}
// CHECK-DAG: @"kvar:cenum.E.$VALUES#internal" = internal global ptr @{{[0-9]+}}
// CHECK-NOT: @"state_global$cenum.E" =
// CHECK-NOT: @CallInitGlobalPossiblyLock({{.*}}@"state_global$cenum.E"

// MODULE: cinterop
// FILE: cenum.def
strictEnums = E
---
enum E { A = 1, B = 5, C = -3 };

// MODULE: main(cinterop)
// FILE: main.kt

@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

import cenum.*

// CHECK-LABEL: define ptr @"kfun:#box(){}kotlin.String"
fun box(): String {
    if (E.A.value != 1 || E.B.value != 5 || E.C.value != -3) return "FAIL 1"
    if (E.B.name != "B" || E.entries[E.C.ordinal] !== E.C) return "FAIL 2"
    if (E.valueOf("C") !== E.C || E.values()[E.A.ordinal] !== E.A) return "FAIL 3"
    return "OK"
}
