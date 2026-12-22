// TARGET_BACKEND: NATIVE
// FILECHECK_STAGE: CStubs

// CHECK-NOT: $adapter
// CHECK-NOT: declare ptr addrspace(1) @Kotlin_Array_get
// CHECK-NOT: $adapter
// CHECK-NOT: declare ptr addrspace(1) @Kotlin_Array_set

// CHECK-LABEL: define ptr addrspace(1) @"kfun:#read(kotlin.Array<kotlin.String>;kotlin.Int){}kotlin.String"
// CHECK-SAME: (ptr addrspace(1) [[array:%[0-9]+]], i32 [[index:%[0-9]+]], ptr {{%[0-9]+}})
// CHECK: store ptr addrspace(1) [[array]], ptr [[arraySlot:%[0-9a-zA-Z_.-]+]]
// CHECK: store i32 [[index]], ptr [[indexSlot:%[0-9a-zA-Z_.-]+]]
// CHECK: [[arrayAs1:%[0-9]+]] = load ptr addrspace(1), ptr [[arraySlot]]
// CHECK: [[indexValue:%[0-9]+]] = load i32, ptr [[indexSlot]]
// CHECK: [[arrayAs0:%[0-9]+]] = addrspacecast ptr addrspace(1) [[arrayAs1]] to ptr
// CHECK: [[resultAs0:%[0-9]+]] = call ptr @Kotlin_Array_get(ptr [[arrayAs0]], i32 [[indexValue]], ptr {{%[0-9]+}})
// CHECK: addrspacecast ptr [[resultAs0]] to ptr addrspace(1)
fun read(array: Array<String>, index: Int): String = array[index]

// CHECK-LABEL: define void @"kfun:#write(kotlin.Array<kotlin.String>;kotlin.Int;kotlin.String){}"
// CHECK-SAME: (ptr addrspace(1) [[array:%[0-9]+]], i32 [[index:%[0-9]+]], ptr addrspace(1) [[value:%[0-9]+]])
// CHECK: store ptr addrspace(1) [[array]], ptr [[arraySlot:%[0-9a-zA-Z_.-]+]]
// CHECK: store i32 [[index]], ptr [[indexSlot:%[0-9a-zA-Z_.-]+]]
// CHECK: store ptr addrspace(1) [[value]], ptr [[valueSlot:%[0-9a-zA-Z_.-]+]]
// CHECK: [[arrayAs1:%[0-9]+]] = load ptr addrspace(1), ptr [[arraySlot]]
// CHECK: [[indexValue:%[0-9]+]] = load i32, ptr [[indexSlot]]
// CHECK: [[valueAs1:%[0-9]+]] = load ptr addrspace(1), ptr [[valueSlot]]
// CHECK: [[arrayAs0:%[0-9]+]] = addrspacecast ptr addrspace(1) [[arrayAs1]] to ptr
// CHECK: [[valueAs0:%[0-9]+]] = addrspacecast ptr addrspace(1) [[valueAs1]] to ptr
// CHECK: call void @Kotlin_Array_set(ptr [[arrayAs0]], i32 [[indexValue]], ptr [[valueAs0]])
fun write(array: Array<String>, index: Int, value: String) {
    array[index] = value
}

// CHECK-LABEL: define ptr addrspace(1) @"kfun:#box(){}kotlin.String"
// CHECK-NOT: $adapter
fun box(): String {
    val array = arrayOf("FAIL")
    write(array, 0, "OK")
    return read(array, 0)
}

// CHECK-DAG: declare ptr @Kotlin_Array_get(ptr, i32, ptr)
// CHECK-DAG: declare void @Kotlin_Array_set(ptr, i32, ptr)
