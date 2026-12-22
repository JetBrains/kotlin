// TARGET_BACKEND: NATIVE
// FILECHECK_STAGE: CStubs
// FREE_COMPILER_ARGS: -opt-in=kotlin.experimental.ExperimentalNativeApi

import kotlin.native.NoInline

class A(val x: Int)

val staticText: String = "OK"

// CHECK-DAG: @"kvar:staticText#internal" = internal global ptr addrspace(1) addrspacecast (ptr [[STATIC_OBJECT:@[0-9]+]] to ptr addrspace(1))
// CHECK-DAG: [[STATIC_OBJECT]] = internal unnamed_addr constant
// CHECK-LABEL: define ptr addrspace(1) @"kfun:#<get-staticText>(){}kotlin.String"(
// CHECK-SAME: ptr {{%[0-9]+}}
// CHECK: load ptr addrspace(1), ptr @"kvar:staticText#internal"

// CHECK-LABEL: define ptr addrspace(1) @"kfun:#identity(A){}A"(ptr addrspace(1)
@NoInline
fun identity(a: A): A = a

// CHECK-LABEL: define i32 @"kfun:#field(A){}kotlin.Int"(ptr addrspace(1)
@NoInline
fun field(a: A): Int = a.x

fun box(): String {
    val a = A(7)
    if (field(identity(a)) != 7) return "FAIL"
    return staticText
}
