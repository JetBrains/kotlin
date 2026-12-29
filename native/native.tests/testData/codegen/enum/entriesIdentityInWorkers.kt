import kotlin.native.concurrent.*

enum class E { A, B, C }

enum class F(val x: Int) { A(1), B(2) }

fun box(): String {
    val workers = Array(4) { Worker.start() }
    val futures = workers.map { worker ->
        worker.execute(TransferMode.SAFE, { }) { Pair(E.entries, F.entries) }
    }
    val results = futures.map { it.result }
    workers.forEach { it.requestTermination().result }
    for ((e, f) in results) {
        if (e !== E.entries) return "FAIL 1"
        if (f !== F.entries) return "FAIL 2"
    }
    return "OK"
}
