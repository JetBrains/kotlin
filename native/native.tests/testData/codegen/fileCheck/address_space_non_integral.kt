// TARGET_BACKEND: NATIVE
// FILECHECK_STAGE: RemoveRedundantSafepoints

// FREE_COMPILER_ARGS: -opt-in=kotlin.experimental.ExperimentalNativeApi

import kotlin.native.NoInline

class Reference(val value: Int)

// Optimizers must not turn object references into integers.
// CHECK-AS1: target datalayout = "{{.*}}-ni:1"
// CHECK-AS1-LABEL: define internal ptr addrspace(1) @"kfun:#identity(Reference){}Reference"
// CHECK-AS1-SAME: (ptr addrspace(1) [[reference:%[0-9]+]], ptr [[returnSlot:%[0-9]+]])
// CHECK-AS1-NOT: ptrtoint
// CHECK-AS1-NOT: inttoptr
// CHECK-AS1: ret ptr addrspace(1) {{%[0-9]+}}

// CHECK-AS0: target datalayout =
// CHECK-AS0-NOT: -ni:1
// CHECK-AS0-LABEL: define internal ptr @"kfun:#identity(Reference){}Reference"
// CHECK-AS0-SAME: (ptr [[reference:%[0-9]+]], ptr [[returnSlot:%[0-9]+]])
// CHECK-AS0-NOT: ptrtoint
// CHECK-AS0-NOT: inttoptr
// CHECK-AS0: ret ptr {{%[0-9]+}}
@NoInline
fun identity(reference: Reference): Reference = reference

fun box(): String {
    val result = identity(Reference(42))
    return if (result.value == 42) "OK" else "FAIL"
}
