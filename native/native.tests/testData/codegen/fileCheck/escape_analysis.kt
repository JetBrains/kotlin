// TARGET_BACKEND: NATIVE
// FILECHECK_STAGE: CStubs
// Escape analysis with static caches is deliberately conservative on this branch (it does not yet store
// the EA result to the cache), so A is not stack-allocated in the cache modes.
// IGNORE_NATIVE: optimizationMode=OPT && cacheMode=STATIC_ONLY_DIST
// IGNORE_NATIVE: optimizationMode=OPT && cacheMode=STATIC_EVERYWHERE

class A(val x: Int)

// CHECK-LABEL: define ptr @"kfun:#box(){}kotlin.String"
fun box(): String {
    // CHECK-DEBUG: call ptr @AllocInstance
    // CHECK-OPT: alloca %"kclassbody:A"
    val a = A(5)
    println(a.x)
// CHECK-LABEL: epilogue:
    return "OK"
}
