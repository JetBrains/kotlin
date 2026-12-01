import kotlin.test.*
import test.*

@Test
fun runTest() {
    assertEquals(1, id(V(1)).x)
    assertEquals(2, unrelated())
}
