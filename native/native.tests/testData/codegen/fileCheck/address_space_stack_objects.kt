// TARGET_BACKEND: NATIVE
// FILECHECK_STAGE: CStubs
// DISABLE_NATIVE: optimizationMode=DEBUG
// DISABLE_NATIVE: optimizationMode=NO
@file:OptIn(kotlin.native.runtime.NativeRuntimeApi::class)
@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

import kotlin.native.Retain
import kotlin.native.runtime.GC

class Slot(val id: Int)

// CHECK-LABEL: define i32 @"kfun:#readLocalScalar(){}kotlin.Int"
// CHECK-NOT: alloca {{.*}}addrspace\(1\)
// CHECK: [[OBJECT:%[0-9a-z_.]+]] = alloca %"kclassbody:Slot#internal"
// CHECK: call void @llvm.memset.p0.i32(ptr [[OBJECT]], i8 0,
// CHECK: [[HEADER:%[0-9a-z_.]+]] = getelementptr inbounds %"kclassbody:Slot#internal", ptr [[OBJECT]], i32 0, i32 0
// CHECK-AS1: [[HEADER_REF:%[0-9a-z_.]+]] = addrspacecast ptr [[HEADER]] to ptr addrspace(1)
// CHECK-AS1: [[HEADER_AS0:%[0-9a-z_.]+]] = addrspacecast ptr addrspace(1) [[HEADER_REF]] to ptr
// CHECK-AS1: call void @UpdateStackRef(ptr {{.*}}, ptr [[HEADER_AS0]])
// CHECK-AS0: call void @UpdateStackRef(ptr {{.*}}, ptr [[HEADER]])
@Retain
fun readLocalScalar(): Int {
    val slot = Slot(42)
    GC.collect()
    return slot.id
}

// CHECK-LABEL: define {{.*}}@"kfun:#fillLocalArray(){}kotlin.Int"
// CHECK-NOT: alloca {{.*}}addrspace\(1\)
// CHECK: [[ARRAY:%[0-9a-z_.]+]] = alloca %"local#Array4#internal{{[^"]*}}"
// CHECK: [[HEADER:%[0-9a-z_.]+]] = getelementptr inbounds %"local#Array4#internal{{[^"]*}}", ptr [[ARRAY]], i32 0, i32 0
// CHECK-AS1: [[HEADER_REF:%[0-9a-z_.]+]] = addrspacecast ptr [[HEADER]] to ptr addrspace(1)
// CHECK-AS1: [[HEADER_AS0:%[0-9a-z_.]+]] = addrspacecast ptr addrspace(1) [[HEADER_REF]] to ptr
// CHECK-AS1: call void @UpdateStackRef(ptr {{.*}}, ptr [[HEADER_AS0]])
// CHECK-AS0: call void @UpdateStackRef(ptr {{.*}}, ptr [[HEADER]])
@Retain
fun fillLocalArray(): Int {
    val array = arrayOfNulls<Slot>(4)
    for (i in 0 until 4) array[i] = Slot(i)
    GC.collect()
    var sum = 0
    for (slot in array) sum += slot!!.id
    return sum
}

fun box(): String {
    val scalar = readLocalScalar()
    val sum = fillLocalArray()
    return if (scalar == 42 && sum == 6) "OK" else "FAIL $scalar $sum"
}
