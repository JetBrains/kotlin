// TARGET_BACKEND: NATIVE
// FILECHECK_STAGE: RemoveRedundantSafepoints

// FREE_COMPILER_ARGS: -opt-in=kotlin.experimental.ExperimentalNativeApi

import kotlin.native.NoInline

class Reference(val value: Int)

// Optimizers must not turn object references into integers.
// CHECK: target datalayout = "{{.*}}-ni:1"
// CHECK-LABEL: define internal ptr addrspace(1) @"kfun:#identity(Reference){}Reference"
// CHECK-SAME: (ptr addrspace(1) [[reference:%[0-9]+]], ptr [[returnSlot:%[0-9]+]])
// CHECK-NOT: ptrtoint
// CHECK-NOT: inttoptr
// CHECK: ret ptr addrspace(1) {{%[0-9]+}}
@NoInline
fun identity(reference: Reference): Reference = reference

fun box(): String {
    val result = identity(Reference(42))
    return if (result.value == 42) "OK" else "FAIL"
}
