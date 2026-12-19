// ONLY_IR_DCE
// CHECK_OPTIMIZED_JS
// ENABLE_UNUSED_PROPERTY_DCE
// RUN_PLAIN_BOX_FUNCTION
// INFER_MAIN_MODULE

// MODULE: array_set_effects
// FILE: lib.kt

external val sharedArray: IntArray
external val sharedObjects: Array<String>

// FUNCTION_HAS_EFFECTS: function=mutateLocal WRITE
@JsExport
fun mutateLocal(): IntArray {
    var local = intArrayOf(1)
    local[0] = 7
    return local
}

// FUNCTION_HAS_EFFECTS: function=mutate WRITE
fun mutate(array: IntArray): Int {
    array[0] = 7
    return 0
}

class Sink(array: IntArray) {
    val unused = mutate(array)
}

@JsExport
fun createSink(): Any = Sink(sharedArray)

// FUNCTION_HAS_EFFECTS: function=mutateObjects WRITE
fun mutateObjects(array: Array<String>): Int { array[0] = "changed"; return 0 }
class ObjectSink(array: Array<String>) { val unused = mutateObjects(array) }
@JsExport fun createObjectSink(): Any = ObjectSink(sharedObjects)

// FILE: test.js

var sharedArray = new Int32Array(1);
var sharedObjects = ["initial"];

function box() {
    sharedArray[0] = 0;
    const sink = this["array_set_effects"].createSink();
    if (sharedArray[0] !== 7)
        return "Array mutation was lost: " + sharedArray[0];
    sharedObjects[0] = "initial";
    this["array_set_effects"].createObjectSink();
    if (sharedObjects[0] !== "changed") return "Generic array mutation was lost: " + sharedObjects[0];
    return "OK";
}
