// TARGET_BACKEND: NATIVE
// FILECHECK_STAGE: RemoveRedundantSafepoints

// FREE_COMPILER_ARGS: -opt-in=kotlin.experimental.ExperimentalNativeApi -Xbinary=kotlinObjectAddressSpace1=false

import kotlin.native.NoInline

class Reference(val value: Int)

// CHECK-NOT: addrspace(1)
// CHECK-NOT: addrspacecast
// CHECK: target datalayout =
// CHECK-NOT: -ni:1
// CHECK-NOT: addrspace(1)
// CHECK-NOT: addrspacecast
// CHECK-LABEL: define internal ptr @"kfun:#identity(Reference){}Reference"
// CHECK-SAME: (ptr [[reference:%[0-9]+]], ptr [[returnSlot:%[0-9]+]])
// CHECK-NOT: ptrtoint
// CHECK-NOT: inttoptr
// CHECK: ret ptr {{%[0-9]+}}
// CHECK-NOT: addrspace(1)
// CHECK-NOT: addrspacecast
@NoInline
fun identity(reference: Reference): Reference = reference

fun box(): String {
    val result = identity(Reference(42))
    return if (result.value == 42) "OK" else "FAIL"
}
