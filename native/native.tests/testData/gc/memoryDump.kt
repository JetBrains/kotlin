// WITH_PLATFORM_LIBS

import kotlin.test.*
import kotlin.experimental.*
import kotlin.native.concurrent.*
import kotlin.native.ref.*
import kotlin.native.runtime.*
import kotlinx.cinterop.*
import platform.posix.*

@ExperimentalForeignApi
class Data {
    // Primitives
    var boolean = false
    var char = 'a'
    var byte = 0.toByte()
    var short = 0.toShort()
    var int = 0
    var long = 0L
    var float = 0f
    var double = 0.0
    var intVector = vectorOf(0, 1, 2, 3)
    var floatVector = vectorOf(0f, 1f, 2f, 3f)
    var nativePtr = 128L.toCPointer<CPointed>().rawValue

    // Nullables
    var booleanOrNull: Boolean? = false
    var charOrNull: Char? = 'a'
    var byteOrNull: Byte? = 0.toByte()
    var shortOrNull: Short? = 0.toShort()
    var intOrNull: Int? = 0
    var lonOrNull: Long? = 0L
    var floatOrNull: Float? = 0f
    var doubleOrNull: Double? = 0.0
    var intVectorOrNull: Vector128? = vectorOf(0, 1, 2, 3)
    var floatVectorOrNull: Vector128? = vectorOf(0f, 1f, 2f, 3f)
    var nativePtrOrNull: NativePtr? = 128L.toCPointer<CPointed>().rawValue

    // Arrays
    var booleanArray = booleanArrayOf(false, true)
    var charArray = charArrayOf('a', 'b')
    var byteArray = byteArrayOf(0, 1)
    var shortArray = shortArrayOf(0, 1)
    var intArray = intArrayOf(0, 1)
    var longArray = longArrayOf(0L, 1L)
    var floatArray = floatArrayOf(0f, 1f)
    var doubleArray = doubleArrayOf(0.0, 1.0)
    var string = "foo"
    var array = arrayOf("foo", "bar")

    // Objects
    var any = Any()
    var anyObject = object : Any() {}
}

@ExperimentalForeignApi
val global = Data()

@ExperimentalForeignApi
@ThreadLocal
val threadLocal = Data()

@ExperimentalForeignApi
@ExperimentalNativeApi
val weakReference = WeakReference(Data())

@Test
@OptIn(ExperimentalNativeApi::class, NativeRuntimeApi::class, ExperimentalForeignApi::class)
fun dumpToFile() {
    val file = requireNotNull(tmpfile()) { "Could not open temporary file" }
    try {
        val fd = fileno(file)
        assertTrue(fd > -1, "Failed to obtain a temporary file descriptor")

        val local = Data()
        assertTrue(Debugging.dumpMemory(fd.toLong()))
        val firstEnd = lseek(fd, 0, SEEK_CUR)
        assertTrue(firstEnd > 0)
        assertTrue(Debugging.dumpMemory(fd.toLong()))
        assertTrue(lseek(fd, 0, SEEK_CUR) > firstEnd)
    } finally {
        assertEquals(0, fclose(file))
    }
}

@OptIn(ExperimentalNativeApi::class, NativeRuntimeApi::class, ExperimentalForeignApi::class)
private fun dumpAndMeasureBytes(options: MemoryDumpOptions?): Long {
    val file = requireNotNull(tmpfile()) { "Could not open temporary file" }
    val fd = fileno(file)
    assertTrue(fd > -1, "Failed to obtain a temporary file descriptor")
    val local = Data()
    val success = if (options == null) {
        Debugging.dumpMemory(fd.toLong())
    } else {
        Debugging.dumpMemory(fd.toLong(), options)
    }
    assertTrue(success)
    val size = lseek(fd, 0, SEEK_END)
    fclose(file)
    return size.toLong()
}

@Test
@OptIn(ExperimentalNativeApi::class, NativeRuntimeApi::class, ExperimentalForeignApi::class, ObsoleteWorkersApi::class)
fun dumpReportsWriteFailure() {
    // Test the device when available, including on SDKs with an unknown OS family.
    // Open without creating or truncating a file on systems without /dev/full.
    val file = fopen("/dev/full", "r+") ?: return
    try {
        val fd = fileno(file)
        assertTrue(fd >= 0)
        val worker = Worker.start()
        try {
            // Keep a heap object larger than the stdio buffer alive across the failed dump.
            val payload = worker.execute(TransferMode.SAFE, {}) { ByteArray(64 * 1024) }.result
            GC.collect()
            assertFalse(Debugging.dumpMemory(fd.toLong()))
            assertEquals(64 * 1024, worker.execute(TransferMode.SAFE, { payload }) { it.size }.result)
            assertTrue(dumpAndMeasureBytes(null) > 0)
        } finally {
            worker.requestTermination().result
        }
    } finally {
        assertEquals(0, fclose(file))
    }
}

@Test
@OptIn(NativeRuntimeApi::class, ExperimentalForeignApi::class)
fun dumpRejectsOutOfRangeDescriptor() {
    val file = requireNotNull(tmpfile()) { "Could not open temporary file" }
    try {
        val fd = fileno(file)
        assertTrue(fd >= 0)
        val start = lseek(fd, 0, SEEK_CUR)
        assertTrue(start >= 0)
        // Truncating either of these to Int would select the open file.
        assertFalse(Debugging.dumpMemory(fd + (1L shl 32)))
        assertFalse(Debugging.dumpMemory(fd - (1L shl 32)))
        assertEquals(start, lseek(fd, 0, SEEK_END))
    } finally {
        fclose(file)
    }
}

@Test
@OptIn(ExperimentalNativeApi::class, NativeRuntimeApi::class, ExperimentalForeignApi::class)
fun dumpOmitPrimitiveArrayPayloadsIsSmaller() {
    val full = dumpAndMeasureBytes(null)
    val omitted = dumpAndMeasureBytes(MemoryDumpOptions(omitPrimitiveArrayPayloads = true))
    assertTrue(omitted < full, "omitted dump ($omitted) should be smaller than full dump ($full)")
}

